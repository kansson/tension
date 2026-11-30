package expo.modules.trainer

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * A Quick Settings tile for the floating controls, so the trainer can be reached without opening
 * the app: tapping it shows the controls, where the trainer is connected, and tapping it again hides
 * them. When the controls cannot be shown, for lack of a permission or because Android refuses to
 * start the service from here, it opens the app instead.
 */
class TrainerTileService : TileService() {
  private var scope: CoroutineScope? = null

  override fun onStartListening() {
    super.onStartListening()
    Trainer.restore(this)
    scope?.cancel()
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { listening ->
      listening.launch { Trainer.state.collect(::render) }
    }
  }

  override fun onStopListening() {
    scope?.cancel()
    scope = null
    super.onStopListening()
  }

  override fun onClick() {
    super.onClick()
    // The controls cannot be drawn over the lock screen.
    if (isLocked) unlockAndRun(::toggle) else toggle()
  }

  private fun toggle() {
    if (Trainer.state.value.overlay) {
      TrainerService.hideOverlay()
    } else if (!TrainerService.showOverlay(this)) {
      openApp()
    }
  }

  private fun render(state: TrainerState) {
    val tile = qsTile ?: return
    tile.state = if (state.overlay) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      tile.subtitle = if (state.connected) {
        getString(R.string.trainer_notification_connected, getString(state.mode.label), state.weightText(this))
      } else {
        getString(state.tileStatusLabel)
      }
    }
    tile.updateTile()
  }

  private fun openApp() {
    val launch = packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startActivityAndCollapse(PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE))
    } else {
      @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
      startActivityAndCollapse(launch)
    }
  }
}
