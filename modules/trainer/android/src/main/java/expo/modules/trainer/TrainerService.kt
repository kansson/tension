package expo.modules.trainer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the trainer connection and the floating controls alive while another app is in front.
 * It runs while the trainer is connecting or connected, or while the controls are showing, and
 * stops itself once neither is true.
 */
class TrainerService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var watcher: Job? = null
  private var overlay: Overlay? = null
  private var lastStart = 0

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    Trainer.restore(this)
    TrainerWake.restore(this)
    instance = this
    val channel = NotificationChannel(CHANNEL, getString(R.string.trainer_channel), NotificationManager.IMPORTANCE_LOW)
    getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    // A service started in the foreground must say so straight away, whatever it was asked to do.
    startInForeground()

    when (intent?.action) {
      ACTION_CONNECT -> Trainer.connect(this, intent.getStringExtra(EXTRA_ADDRESS))
      ACTION_SHOW_OVERLAY -> showOverlay(intent.getBooleanExtra(EXTRA_MINIMISED, false))
      ACTION_STOP -> stopAll()
    }

    lastStart = startId
    // Watch only once the first command has run, or the idle start state would stop the service.
    if (watcher == null) watcher = scope.launch { Trainer.state.collect(::onState) }
    return START_NOT_STICKY
  }

  private fun startInForeground() {
    val notification = notification(Trainer.state.value)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
    } else {
      startForeground(NOTIFICATION, notification)
    }
  }

  override fun onDestroy() {
    hideOverlay()
    // Stopped while idle, the state keeps the problem that ended the connection, for the app to show.
    if (Trainer.state.value.connection != Connection.IDLE) Trainer.disconnect()
    scope.cancel()
    instance = null
    super.onDestroy()
  }

  private fun onState(state: TrainerState) {
    if (state.connection == Connection.IDLE && overlay == null) {
      stopForeground(STOP_FOREGROUND_REMOVE)
      // Not while a newer start is on its way, which must still reach startForeground.
      stopSelf(lastStart)
      return
    }
    getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(state))
  }

  private fun showOverlay(minimised: Boolean) {
    if (overlay != null || !Settings.canDrawOverlays(this)) return
    overlay = Overlay(this, minimised, onClose = ::hideOverlay).also { it.show() }
    Trainer.setOverlayVisible(true)
  }

  private fun hideOverlay() {
    overlay?.hide() ?: return
    overlay = null
    Trainer.setOverlayVisible(false)
  }

  private fun stopAll() {
    hideOverlay()
    Trainer.disconnect()
  }

  private fun notification(state: TrainerState): Notification {
    val launch = packageManager.getLaunchIntentForPackage(packageName)
    val content = launch?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) }
    val text = if (state.connected) {
      getString(R.string.trainer_notification_connected, getString(state.mode.label), state.weightText(this))
    } else {
      getString(state.statusLabel)
    }

    val builder = Notification.Builder(this, CHANNEL)
      .setSmallIcon(R.drawable.trainer_notification)
      .setContentTitle(state.deviceName ?: getString(R.string.trainer_fallback_name))
      .setContentText(text)
      .setContentIntent(content)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setCategory(Notification.CATEGORY_SERVICE)

    if (overlay == null && Settings.canDrawOverlays(this)) {
      builder.addAction(action(ACTION_SHOW_OVERLAY, R.string.trainer_notification_show, 1))
    }
    builder.addAction(action(ACTION_STOP, R.string.trainer_notification_stop, 2))
    return builder.build()
  }

  private fun action(name: String, label: Int, code: Int): Notification.Action {
    val intent = Intent(this, TrainerService::class.java).setAction(name)
    val pending = PendingIntent.getForegroundService(this, code, intent, PendingIntent.FLAG_IMMUTABLE)
    return Notification.Action.Builder(null, getString(label), pending).build()
  }

  companion object {
    private const val CHANNEL = "trainer"
    private const val NOTIFICATION = 1
    private const val ACTION_CONNECT = "expo.modules.trainer.CONNECT"
    private const val ACTION_SHOW_OVERLAY = "expo.modules.trainer.SHOW_OVERLAY"
    private const val ACTION_STOP = "expo.modules.trainer.STOP"
    private const val EXTRA_ADDRESS = "expo.modules.trainer.ADDRESS"
    private const val EXTRA_MINIMISED = "expo.modules.trainer.MINIMISED"

    private var instance: TrainerService? = null
    private val main = Handler(Looper.getMainLooper())

    /**
     * Connects to the first trainer found, or only to the one at [address]. Android 14 refuses a
     * connected-device service without the Bluetooth permissions, so the service only starts once
     * they are granted.
     */
    fun connect(context: Context, address: String? = null) {
      if (!Trainer.hasPermissions(context)) {
        Trainer.connect(context, address)
        return
      }
      start(context, Intent(context, TrainerService::class.java).setAction(ACTION_CONNECT).putExtra(EXTRA_ADDRESS, address))
    }

    /**
     * Shows the floating controls, as the panel or [minimised] to the bubble. Returns false when
     * they cannot be shown yet, for lack of a permission or because Android refused to start the
     * service.
     */
    fun showOverlay(context: Context, minimised: Boolean = false): Boolean {
      if (!Settings.canDrawOverlays(context) || !Trainer.hasPermissions(context)) return false
      return start(context, Intent(context, TrainerService::class.java).setAction(ACTION_SHOW_OVERLAY).putExtra(EXTRA_MINIMISED, minimised))
    }

    /** Callable from any thread, such as the JS one: the window only changes on the main thread. */
    fun hideOverlay() {
      main.post { instance?.hideOverlay() }
    }

    /**
     * Android refuses a foreground service started from the background, such as from the Quick
     * Settings tile when it allows no exemption; its ForegroundServiceStartNotAllowedException is
     * an IllegalStateException.
     */
    private fun start(context: Context, intent: Intent): Boolean = try {
      context.startForegroundService(intent)
      true
    } catch (refused: IllegalStateException) {
      Log.w("Trainer", "The trainer service could not start", refused)
      false
    }
  }
}
