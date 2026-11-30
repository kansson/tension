package expo.modules.androidcomponents

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.lerp
import androidx.compose.ui.unit.dp
import expo.modules.kotlin.views.ComposeProps
import expo.modules.kotlin.views.FunctionalComposableScope
import expo.modules.kotlin.views.OptimizedComposeProps

@OptimizedComposeProps
data class MainActionProps(
  val label: String = "",
  // Halting something, such as releasing the trainer: drawn in the error colour instead of primary.
  val stop: Boolean = false
) : ComposeProps

/**
 * A screen's main action as one large filled button that takes all the room it is given, at
 * least 64 dp tall. Going between start and stop springs the colour across and swaps the label,
 * which grows in a tall space, and the press ticks like a switch turning on or off. Pressed, it
 * squeezes its corners, and short taps stay visible long enough to show it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FunctionalComposableScope.MainActionContent(props: MainActionProps, onPress: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val motion = MaterialTheme.motionScheme
  val haptics = LocalHapticFeedback.current
  val pressScope = rememberCoroutineScope()
  val interaction = remember(pressScope) { PressPulseInteractionSource(pressScope) }
  val pressed by interaction.collectIsPressedAsState()
  val corner by animateDpAsState(if (pressed) SQUEEZED else ROUND, motion.fastSpatialSpec(), label = "main-action-corner")
  val container by animateColorAsState(
    if (props.stop) colors.error else colors.primary,
    motion.defaultEffectsSpec(),
    label = "main-action-container"
  )
  val content by animateColorAsState(
    if (props.stop) colors.onError else colors.onPrimary,
    motion.defaultEffectsSpec(),
    label = "main-action-content"
  )
  val press = {
    haptics.performHapticFeedback(if (props.stop) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
    onPress()
  }

  BoxWithConstraints(Modifier.fillMaxWidth()) {
    // In a list, where nothing bounds its height, it keeps 64 dp and a small label.
    val height = if (constraints.hasBoundedHeight) maxHeight.coerceAtLeast(MIN_HEIGHT) else MIN_HEIGHT
    // The label grows with the button, so it scales smoothly as the room above it changes.
    val growth = ((height - MIN_HEIGHT) / (LARGE_AT - MIN_HEIGHT)).coerceIn(0f, 1f)
    val style = lerp(MaterialTheme.typography.titleMedium, MaterialTheme.typography.displayMedium, growth)

    Surface(
      onClick = {
        interaction.pulseIfIdle()
        press()
      },
      shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
      color = container,
      contentColor = content,
      interactionSource = interaction,
      modifier = Modifier.fillMaxWidth().height(height).clearAndSetSemantics {
        contentDescription = props.label
        role = Role.Button
        onClick { press(); true }
      }
    ) {
      Box(contentAlignment = Alignment.Center) {
        AnimatedContent(
          targetState = props.label,
          transitionSpec = {
            (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.8f)) togetherWith
              (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.8f))
          },
          label = "main-action-label"
        ) { label ->
          Text(label, style = style, color = Color.Unspecified)
        }
      }
    }
  }
}

private val MIN_HEIGHT = 64.dp

/** From this height up, the label is at its largest. */
private val LARGE_AT = 200.dp

private val ROUND = 32.dp
private val SQUEEZED = 16.dp
