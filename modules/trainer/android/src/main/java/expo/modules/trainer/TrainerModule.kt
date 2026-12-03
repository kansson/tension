package expo.modules.trainer

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import expo.modules.kotlin.Promise
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The JS face of [Trainer] and [TrainerService]. */
class TrainerModule : Module() {
  private val context
    get() = appContext.reactContext ?: throw Exceptions.ReactContextLost()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val watchers = mutableMapOf<String, Job>()
  private val main = Handler(Looper.getMainLooper())

  override fun definition() = ModuleDefinition {
    Name("Trainer")

    OnCreate {
      appContext.reactContext?.let { context ->
        Trainer.restore(context)
        // Android's companion devices are asked on the main thread, as the rest of TrainerWake is.
        main.post { TrainerWake.restore(context) }
      }
    }

    Events(STATE, WORKOUT, HISTORY, SAVED)

    OnStartObserving(STATE) { watch(STATE, Trainer.state) { it.toMap() } }

    OnStopObserving(STATE) { unwatch(STATE) }

    OnStartObserving(WORKOUT) { watch(WORKOUT, Trainer.workout) { it.toMap() } }

    OnStopObserving(WORKOUT) { unwatch(WORKOUT) }

    OnStartObserving(HISTORY) { watch(HISTORY, Trainer.history, ::historyMap) }

    OnStopObserving(HISTORY) { unwatch(HISTORY) }

    OnStartObserving(SAVED) { watch(SAVED, TrainerWake.state) { it.toMap() } }

    OnStopObserving(SAVED) { unwatch(SAVED) }

    Function("getState") { Trainer.state.value.toMap() }

    Function("getWorkout") { Trainer.workout.value.toMap() }

    Function("getHistory") { historyMap(Trainer.history.value) }

    Function("getSaved") { TrainerWake.state.value.toMap() }

    // Saves the connected trainer in place of any saved before, which Android confirms in its own
    // dialog. Resolves `saved`, `notSaved`, `busy` or `unavailable`.
    AsyncFunction("saveTrainer") { promise: Promise ->
      val activity = appContext.currentActivity
      onMain {
        if (activity == null) {
          promise.resolve(SaveResult.UNAVAILABLE.id)
        } else {
          TrainerWake.save(activity) { promise.resolve(it.id) }
        }
      }
    }

    OnActivityResult { _, payload ->
      if (payload.requestCode == TrainerWake.REQUEST_SAVE) onMain { TrainerWake.onSaveResult(payload.resultCode) }
    }

    Function("declineTrainer") { address: String -> onMain { TrainerWake.decline(address) } }

    Function("setOpenOnConnect") { id: String ->
      val open = OpenOnConnect.fromId(id) ?: throw IllegalArgumentException("Unknown choice: $id")
      onMain { TrainerWake.setOpen(open) }
    }

    Function("forgetTrainer") { onMain { TrainerWake.forget() } }

    Function("hasPermissions") { Trainer.hasPermissions(context) }

    // Bluetooth alone: each permission is asked for where it is first needed.
    AsyncFunction("requestPermissions") { promise: Promise ->
      val permissions = appContext.permissions ?: throw Exceptions.PermissionsModuleNotFound()
      permissions.askForPermissions({ promise.resolve(Trainer.hasPermissions(context)) }, *Trainer.bluetoothPermissions)
    }

    Function("hasNotifications") { notificationsAllowed() }

    // Notifications are optional: the trainer still connects without them, only less visibly.
    // Before Android 13 there is nothing to ask; they are allowed unless turned off in settings.
    AsyncFunction("requestNotifications") { promise: Promise ->
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notificationsAllowed()) {
        return@AsyncFunction promise.resolve(notificationsAllowed())
      }
      val permissions = appContext.permissions ?: throw Exceptions.PermissionsModuleNotFound()
      permissions.askForPermissions({ promise.resolve(notificationsAllowed()) }, Manifest.permission.POST_NOTIFICATIONS)
    }

    Function("openNotificationSettings") {
      val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      startActivity(intent)
    }

    Function("canDrawOverlays") { Settings.canDrawOverlays(context) }

    Function("openOverlaySettings") {
      startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri()))
    }

    Function("openAppSettings") {
      startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri()))
    }

    Function("canChooseLanguage") { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU }

    Function("openLanguageSettings") {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, packageUri()))
      }
    }

    Function("requestBluetooth") {
      if (Trainer.hasPermissions(context)) startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }

    Function("connect") { TrainerService.connect(context) }

    // The trainer is driven from the main thread, as its session and the floating controls are, so
    // intents from JS never race them.
    Function("disconnect") { onMain { Trainer.disconnect() } }

    Function("showOverlay") { TrainerService.showOverlay(context) }

    Function("hideOverlay") { TrainerService.hideOverlay() }

    Function("setRunning") { on: Boolean -> onMain { Trainer.setRunning(on) } }

    Function("setMode") { id: String ->
      val mode = Mode.fromId(id) ?: throw IllegalArgumentException("Unknown mode: $id")
      onMain { Trainer.setMode(mode) }
    }

    Function("setWeight") { weight: Double -> onMain { Trainer.setWeight(weight) } }

    Function("stepWeight") { direction: Int -> onMain { Trainer.stepWeight(direction) } }

    Function("setWeightView") { id: String ->
      val view = WeightView.fromId(id) ?: throw IllegalArgumentException("Unknown weight view: $id")
      onMain { Trainer.setWeightView(view) }
    }

    Function("startSet") { onMain { Trainer.startSet() } }

    Function("setRepSound") { on: Boolean -> onMain { Trainer.setRepSound(on) } }

    Function("setRepSoundLevel") { id: String ->
      val level = RepSoundLevel.fromId(id) ?: throw IllegalArgumentException("Unknown rep sound level: $id")
      onMain { Trainer.setRepSoundLevel(level) }
    }

    Function("setSimulated") { on: Boolean -> onMain { Trainer.setSimulated(on) } }

    OnDestroy {
      scope.cancel()
    }
  }

  /**
   * Sends every value of [flow] to JS as [event] while someone listens: the current one at once,
   * then each change.
   */
  private fun <T> watch(event: String, flow: StateFlow<T>, toMap: (T) -> Map<String, Any?>) {
    watchers.remove(event)?.cancel()
    watchers[event] = scope.launch {
      flow.collect { value ->
        // One event JS could not take must not stop the ones after it, or the app would freeze.
        runCatching { sendEvent(event, toMap(value)) }
      }
    }
  }

  private fun unwatch(event: String) {
    watchers.remove(event)?.cancel()
  }

  private fun historyMap(sets: List<SetRecord>): Map<String, Any?> = mapOf("sets" to sets.map { it.toMap() })

  private fun packageUri() = Uri.parse("package:${context.packageName}")

  private fun notificationsAllowed() =
    context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

  private fun onMain(block: () -> Unit) {
    main.post(block)
  }

  private fun startActivity(intent: Intent) {
    val activity = appContext.currentActivity
    if (activity != null) {
      activity.startActivity(intent)
    } else {
      context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }

  private companion object {
    const val STATE = "onStateChange"
    const val WORKOUT = "onWorkoutChange"
    const val HISTORY = "onHistoryChange"
    const val SAVED = "onSavedChange"
  }
}
