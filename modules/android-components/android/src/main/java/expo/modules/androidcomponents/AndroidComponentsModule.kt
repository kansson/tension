package expo.modules.androidcomponents

import android.content.res.Configuration
import android.content.res.Resources
import android.view.View
import com.facebook.react.ReactActivity
import expo.modules.kotlin.Promise
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import expo.modules.ui.ExpoUIView

class AndroidComponentsModule : Module() {
  override fun definition() = ModuleDefinition {
    Name("AndroidComponents")

    // A committed back swipe is about to dismiss the top screen natively.
    Events("onNativeDismissal")

    OnCreate {
      StackBack.onDismissing = { sendEvent("onNativeDismissal", emptyMap<String, Any>()) }
    }

    OnDestroy {
      StackBack.onDismissing = null
    }

    // At the root screen the system takes Back, for its predictive back-to-home; elsewhere React
    // Native does, and stack screens get the system's cross-activity predictive back. The app
    // calls this as it starts, so it is also where the stack's screens begin to wait for their
    // first frame before they open (StackEnter). A screen above the root takes Back whatever is
    // asked (StackBack.apply).
    Function("setReactNativeBack") { enabled: Boolean ->
      StackBack.wanted = enabled
      val activity = appContext.currentActivity as? ReactActivity ?: return@Function false
      activity.runOnUiThread {
        StackEnter.register(activity)
        StackBack.of(activity).apply()
      }
      true
    }

    // An activity created again, such as after a font or display size change, takes up what the
    // app last asked, as the app does not ask again.
    OnActivityEntersForeground {
      val activity = appContext.currentActivity as? ReactActivity ?: return@OnActivityEntersForeground
      activity.runOnUiThread {
        StackEnter.register(activity)
        StackBack.of(activity).apply()
      }
    }

    // Back through the activity's dispatcher, so every registered back handler still runs.
    Function("navigateBack") {
      val activity = appContext.currentActivity as? ReactActivity ?: return@Function false
      activity.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
      true
    }

    // A closing screen keeps its last frame through the stack's exit transition.
    AsyncFunction("freezeScreen") { tag: Int, promise: Promise ->
      val activity = appContext.currentActivity
      val view = appContext.findView<View>(tag)
      if (activity == null || view == null) return@AsyncFunction promise.resolve(false)
      ScreenFreeze.freeze(activity, view) { promise.resolve(it) }
    }.runOnQueue(Queues.MAIN)

    // A predictive back removes its screen natively first; such a screen has nothing to freeze.
    Function("takeNativeDismissal") { StackBack.takeNativeDismissal() }

    AsyncFunction("thawScreen") { tag: Int ->
      appContext.findView<View>(tag)?.let { ScreenFreeze.thaw(it) }
    }.runOnQueue(Queues.MAIN)

    // A picture of the window over it, until the change underneath is drawn and it fades out.
    AsyncFunction("coverWindow") { promise: Promise ->
      val activity = appContext.currentActivity ?: return@AsyncFunction promise.resolve(false)
      WindowCrossfade.cover(activity) { promise.resolve(it) }
    }.runOnQueue(Queues.MAIN)

    AsyncFunction("uncoverWindow") {
      WindowCrossfade.uncover()
    }.runOnQueue(Queues.MAIN)

    // The phone's own dark mode, whatever the app's theme overrides it with.
    Function("systemIsDark") {
      val mode = Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
      mode == Configuration.UI_MODE_NIGHT_YES
    }

    ExpoUIView<ScaffoldProps>("ScaffoldView") {
      val onSnackbarDismiss by Event<Unit>()

      Content { props ->
        ScaffoldContent(props) { onSnackbarDismiss(Unit) }
      }
    }

    ExpoUIView<AppBarProps>("TopAppBarView") {
      Content { props ->
        TopAppBarContent(props, large = false)
      }
    }

    ExpoUIView<AppBarProps>("LargeTopAppBarView") {
      Content { props ->
        TopAppBarContent(props, large = true)
      }
    }

    View(FillColumnView::class)

    ExpoUIView<ConnectedButtonGroupProps>("ConnectedButtonGroupView") {
      val onItemPress by Event<ButtonGroupPressEvent>()

      Content { props ->
        ConnectedButtonGroupContent(props) { index -> onItemPress(ButtonGroupPressEvent(index)) }
      }
    }

    ExpoUIView<DualValueProps>("DualValueView") {
      Content { props ->
        DualValueContent(props)
      }
    }

    ExpoUIView<StepperActionsProps>("StepperActionsView") {
      val onDecrease by Event<Unit>()
      val onIncrease by Event<Unit>()
      val onSwitch by Event<Unit>()

      Content { props ->
        StepperActionsContent(props, { onDecrease(Unit) }, { onIncrease(Unit) }, { onSwitch(Unit) })
      }
    }

    ExpoUIView<MainActionProps>("MainActionView") {
      val onPress by Event<Unit>()

      Content { props ->
        MainActionContent(props) { onPress(Unit) }
      }
    }

    ExpoUIView<CrossfadeProps>("CrossfadeView") {
      Content { props ->
        CrossfadeContent(props)
      }
    }

    ExpoUIView<HandleMetersProps>("HandleMetersView") {
      val onAction by Event<Unit>()

      Content { props ->
        HandleMetersContent(props) { onAction(Unit) }
      }
    }

    ExpoUIView<ModalSheetProps>("ModalSheetView") {
      val hide by AsyncFunction()
      val onDismissRequest by Event<Unit>()

      Content { _ ->
        ModalSheetContent(hide) { onDismissRequest(Unit) }
      }
    }

    View(SheetListView::class)
  }
}
