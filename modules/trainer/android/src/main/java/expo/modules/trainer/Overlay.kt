package expo.modules.trainer

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * The floating controls: a Compose window drawn over other apps through the system alert window
 * permission. A service has no lifecycle or saved state of its own, so the window provides them
 * for Compose. Each instance is shown once; the service makes a new one to show the controls again.
 * With [minimised] it opens as the bubble rather than the panel.
 */
internal class Overlay(
  private val context: Context,
  private val minimised: Boolean,
  private val onClose: () -> Unit
) :
  LifecycleOwner, SavedStateRegistryOwner {
  private val registry = LifecycleRegistry(this)
  private val savedState = SavedStateRegistryController.create(this)
  private val windowManager = context.getSystemService(WindowManager::class.java)
  private var view: ComposeView? = null

  override val lifecycle: Lifecycle
    get() = registry

  override val savedStateRegistry: SavedStateRegistry
    get() = savedState.savedStateRegistry

  private val params = WindowManager.LayoutParams(
    WindowManager.LayoutParams.WRAP_CONTENT,
    WindowManager.LayoutParams.WRAP_CONTENT,
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    // Never takes focus or the keyboard from the app underneath.
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
    PixelFormat.TRANSLUCENT
  ).apply {
    gravity = Gravity.TOP or Gravity.START
    x = position.first
    y = position.second
  }

  fun show() {
    savedState.performAttach()
    savedState.performRestore(null)
    registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

    val composeView = ComposeView(context).apply {
      setViewTreeLifecycleOwner(this@Overlay)
      setViewTreeSavedStateRegistryOwner(this@Overlay)
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(this@Overlay))
      setContent {
        OverlayTheme {
          // The window wraps its content, so without this room the panel's and the bubble's
          // shadows were cut off at its square edges and showed as dark corners.
          Box(Modifier.padding(16.dp)) {
            OverlayControls(minimised = minimised, onMove = ::move, onClose = onClose)
          }
        }
      }
    }
    view = composeView
    windowManager.addView(composeView, params)
    registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
  }

  fun hide() {
    registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    view?.let(windowManager::removeViewImmediate)
    view = null
  }

  /** Moves the window by a drag in pixels, keeping it on screen. */
  private fun move(dx: Float, dy: Float) {
    val view = view ?: return
    val screen = context.resources.displayMetrics
    params.x = (params.x + dx.toInt()).coerceIn(0, (screen.widthPixels - view.width).coerceAtLeast(0))
    params.y = (params.y + dy.toInt()).coerceIn(0, (screen.heightPixels - view.height).coerceAtLeast(0))
    position = params.x to params.y
    windowManager.updateViewLayout(view, params)
  }

  private companion object {
    /** Where the controls were last left, for as long as the process lives. */
    var position = 48 to 320
  }
}
