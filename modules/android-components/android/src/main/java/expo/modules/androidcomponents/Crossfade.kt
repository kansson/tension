package expo.modules.androidcomponents

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import expo.modules.kotlin.views.ComposeProps
import expo.modules.kotlin.views.FunctionalComposableScope
import expo.modules.kotlin.views.OptimizedComposeProps
import expo.modules.ui.UIComposableScope
import expo.modules.ui.findChildSlotView
import expo.modules.ui.renderSlot

@OptimizedComposeProps
data class CrossfadeProps(
  // The page showing, drawn from the slot `page:<name>`.
  val page: String = ""
) : ComposeProps

/**
 * One of several pages of content, each in a slot of its own. Changing the page fades the old one
 * out and the new one in, Material's fade through, while the height eases from one to the other
 * in the same time, so what sits below moves with it. A page taller than the height so far is cut
 * off there rather than drawn over what is below. Only the page showing is composed.
 */
@Composable
fun FunctionalComposableScope.CrossfadeContent(props: CrossfadeProps) {
  // Registers this scope so pages attached after the first composition recompose.
  Children(UIComposableScope(), filter = { false })

  AnimatedContent(
    targetState = props.page,
    modifier = Modifier.fillMaxWidth(),
    transitionSpec = {
      fadeIn(tween(FADE_IN_MS, delayMillis = FADE_OUT_MS)) togetherWith fadeOut(tween(FADE_OUT_MS)) using
        SizeTransform(clip = true) { _, _ -> tween(FADE_OUT_MS + FADE_IN_MS, easing = Emphasized) }
    },
    contentAlignment = Alignment.TopCenter,
    label = "crossfade"
  ) { page ->
    findChildSlotView(view, "page:$page")?.renderSlot()
  }
}

/** Material's fade through: the old content leaves quickly, then the new arrives. */
private const val FADE_OUT_MS = 100
private const val FADE_IN_MS = 300

/** Material's emphasized easing, for a change of size across much of the screen. */
private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
