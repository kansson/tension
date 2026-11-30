package expo.modules.androidcomponents

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import expo.modules.kotlin.views.ComposeProps
import expo.modules.kotlin.views.FunctionalComposableScope
import expo.modules.kotlin.views.OptimizedComposeProps
import expo.modules.ui.UIComposableScope
import expo.modules.ui.findChildSlotView
import expo.modules.ui.renderSlot

@OptimizedComposeProps
data class StepperActionsProps(
  val decreaseLabel: String = "",
  val increaseLabel: String = "",
  val switchLabel: String = "",
  val decreaseEnabled: Boolean = true,
  val increaseEnabled: Boolean = true
) : ComposeProps

/**
 * A stepper's buttons, joined below the card showing its value: − and + share the width, and a
 * narrower button at the end switches how the value is read. Square on top against the card and
 * round below, they are tonal icon buttons; a pressed one springs its inner bottom corners round
 * and keeps short taps visible, like the connected actions.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FunctionalComposableScope.StepperActionsContent(
  props: StepperActionsProps,
  onDecrease: () -> Unit,
  onIncrease: () -> Unit,
  onSwitch: () -> Unit
) {
  // Registers this scope so icon slots that change after the first composition recompose.
  Children(UIComposableScope(), filter = { false })

  val buttons = listOf(
    StepperButton("decreaseIcon", props.decreaseLabel, props.decreaseEnabled, onDecrease),
    StepperButton("increaseIcon", props.increaseLabel, props.increaseEnabled, onIncrease),
    StepperButton("switchIcon", props.switchLabel, true, onSwitch)
  )

  Row(
    modifier = Modifier.fillMaxWidth().height(56.dp),
    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
  ) {
    buttons.forEachIndexed { index, button ->
      val width = if (index == buttons.lastIndex) Modifier.width(72.dp) else Modifier.weight(1f)
      StepperActionButton(
        button,
        startCorner = if (index == 0) Corner.OUTER else Corner.INNER,
        endCorner = if (index == buttons.lastIndex) Corner.OUTER else Corner.INNER,
        modifier = width.fillMaxHeight(),
        icon = findChildSlotView(view, button.slot)?.let { { it.renderSlot() } }
      )
    }
  }
}

private class StepperButton(val slot: String, val label: String, val enabled: Boolean, val onPress: () -> Unit)

private enum class Corner { OUTER, INNER }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StepperActionButton(
  button: StepperButton,
  startCorner: Corner,
  endCorner: Corner,
  modifier: Modifier,
  icon: (@Composable () -> Unit)?
) {
  val colors = MaterialTheme.colorScheme
  val pressScope = rememberCoroutineScope()
  val interaction = remember(pressScope) { PressPulseInteractionSource(pressScope) }
  val pressed by interaction.collectIsPressedAsState()
  val fast = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
  val round = 28.dp
  val inner by animateDpAsState(if (pressed) round else 8.dp, fast, label = "stepper-inner-corner")
  val bottomStart = if (startCorner == Corner.OUTER) round else inner
  val bottomEnd = if (endCorner == Corner.OUTER) round else inner

  Surface(
    onClick = {
      interaction.pulseIfIdle()
      button.onPress()
    },
    enabled = button.enabled,
    shape = RoundedCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomStart = bottomStart, bottomEnd = bottomEnd),
    color = if (button.enabled) colors.secondaryContainer else colors.onSurface.copy(alpha = 0.12f),
    contentColor = if (button.enabled) colors.onSecondaryContainer else colors.onSurface.copy(alpha = 0.38f),
    interactionSource = interaction,
    modifier = modifier.semantics {
      contentDescription = button.label
      role = Role.Button
    }
  ) {
    Box(contentAlignment = Alignment.Center) { icon?.invoke() }
  }
}
