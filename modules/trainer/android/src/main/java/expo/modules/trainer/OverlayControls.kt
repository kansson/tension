package expo.modules.trainer

import android.os.Build
import android.view.MotionEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlinx.coroutines.delay

/** The app's dynamic Material palette, so the controls match the app and the wallpaper. */
@Composable
internal fun OverlayTheme(content: @Composable () -> Unit) {
  val context = LocalContext.current
  val dark = isSystemInDarkTheme()
  val colors = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
      if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    dark -> darkColorScheme()
    else -> lightColorScheme()
  }
  MaterialTheme(colorScheme = colors, content = content)
}

/** The floating panel, or a small bubble showing the weight while minimised. */
@Composable
internal fun OverlayControls(minimised: Boolean, onMove: (Float, Float) -> Unit, onClose: () -> Unit) {
  val state by Trainer.state.collectAsState()
  var expanded by rememberSaveable { mutableStateOf(!minimised) }

  if (expanded) {
    Panel(state, onMove, onCollapse = { expanded = false }, onClose)
  } else {
    Bubble(state, onMove, onExpand = { expanded = true })
  }
}

/**
 * The app's trainer screen in small: the same cards on the screen's colour, the mode buttons in
 * their pill, the weight card with its buttons joined below, and the large start button, each
 * springing its shape when pressed as in the app. Everything is a size down to fit over another app.
 */
@Composable
private fun Panel(state: TrainerState, onMove: (Float, Float) -> Unit, onCollapse: () -> Unit, onClose: () -> Unit) {
  val colors = MaterialTheme.colorScheme

  Surface(
    shape = RoundedCornerShape(PANEL_CORNER),
    color = colors.surface,
    shadowElevation = 8.dp,
    modifier = Modifier.width(296.dp)
  ) {
    Column(
      modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        // The title is the handle: dragging it moves the window.
        Column(
          modifier = Modifier
            .weight(1f)
            .dragToMove(onMove)
            .padding(start = 4.dp, top = 8.dp, bottom = 8.dp)
        ) {
          Text(
            state.deviceName ?: stringResource(R.string.trainer_fallback_name),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            stringResource(state.statusLabel),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 2
          )
        }
        IconButton(onClick = onCollapse) {
          Icon(painterResource(R.drawable.trainer_collapse), stringResource(R.string.trainer_collapse))
        }
        IconButton(onClick = onClose) {
          Icon(painterResource(R.drawable.trainer_close), stringResource(R.string.trainer_close))
        }
      }

      if (state.connected) {
        Controls(state)
      } else {
        Connect(state)
      }
    }
  }
}

@Composable
private fun Controls(state: TrainerState) {
  val colors = MaterialTheme.colorScheme
  val haptics = LocalHapticFeedback.current

  Modes(state)
  Stepper(state)
  // Ticks like a switch, as in the app, so the press is felt without looking.
  MainButton(
    label = stringResource(if (state.running) R.string.trainer_stop else R.string.trainer_start),
    stop = state.running,
    onPress = {
      haptics.performHapticFeedback(if (state.running) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
      Trainer.setRunning(!state.running)
    }
  )

  state.faultLabel?.let {
    Text(
      stringResource(it, state.fault),
      style = MaterialTheme.typography.bodySmall,
      color = colors.error,
      modifier = Modifier.padding(horizontal = 4.dp)
    )
  }
}

@Composable
private fun Connect(state: TrainerState) {
  val context = LocalContext.current

  when {
    state.connection != Connection.IDLE -> LinearProgressIndicator(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp, vertical = 8.dp)
    )
    // A permission can only be granted from the app.
    state.problem == Problem.PERMISSION -> MainButton(stringResource(R.string.trainer_open_app)) {
      context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ?.let(context::startActivity)
    }
    else -> MainButton(stringResource(R.string.trainer_connect)) { Trainer.connect(context) }
  }
}

/**
 * The modes as the app's connected button group: tonal icon buttons in a pill-shaped card, the
 * chosen one filled, fully round and widened to show its name, and a pressed one springing its
 * corners round and giving up some width to its neighbours.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Modes(state: TrainerState) {
  val colors = MaterialTheme.colorScheme
  val pressScope = rememberCoroutineScope()

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(ROUND + MODES_PADDING))
      .background(colors.surfaceContainerHigh)
      .padding(MODES_PADDING),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Mode.entries.forEachIndexed { index, mode ->
      val label = stringResource(mode.label)
      val checked = state.mode == mode
      val interaction = remember(pressScope) { PressPulseInteractionSource(pressScope) }
      val pressed by interaction.collectIsPressedAsState()
      val share by animateFloatAsState(
        (if (checked) 28f + label.length * 7f else 28f) * (if (pressed) PRESSED_SHARE else 1f),
        MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "mode-width"
      )

      ToggleButton(
        checked = checked,
        onCheckedChange = {
          interaction.pulseIfIdle()
          Trainer.setMode(mode)
        },
        interactionSource = interaction,
        colors = ToggleButtonDefaults.colors(
          containerColor = colors.secondaryContainer,
          contentColor = colors.onSecondaryContainer,
          checkedContainerColor = colors.primary,
          checkedContentColor = colors.onPrimary
        ),
        shapes = connectedShapes(leading = index == 0, trailing = index == Mode.entries.lastIndex),
        contentPadding = PaddingValues(horizontal = 6.dp),
        modifier = Modifier
          .weight(share)
          .height(BUTTON_HEIGHT)
          .semantics {
            role = Role.RadioButton
            contentDescription = label
          }
      ) {
        Icon(painterResource(mode.icon), contentDescription = null, modifier = Modifier.size(20.dp))
        AnimatedVisibility(
          visible = checked,
          enter = fadeIn() + expandHorizontally(),
          exit = fadeOut() + shrinkHorizontally()
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(4.dp))
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
          }
        }
      }
    }
  }
}

/** Round at the group's ends, tight where buttons meet, and fully round while pressed or checked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun connectedShapes(leading: Boolean, trailing: Boolean): ToggleButtonShapes {
  val start = CornerSize(if (leading) ROUND else 12.dp)
  val end = CornerSize(if (trailing) ROUND else 12.dp)
  val round = RoundedCornerShape(ROUND)

  return ToggleButtonShapes(
    shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
    pressedShape = round,
    checkedShape = round
  )
}

/**
 * The weight as in the app: a card reading it both ways, the selected reading large, with − and +
 * joined below it and a narrower button switching which reading they step.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Stepper(state: TrainerState) {
  val colors = MaterialTheme.colorScheme
  val switchLabel = if (state.weightView == WeightView.TOTAL) R.string.trainer_switch_to_each else R.string.trainer_switch_to_total

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
        .background(colors.surfaceContainerHigh)
        .padding(vertical = 10.dp, horizontal = 12.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Readings(state)
    }
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(BUTTON_HEIGHT),
      horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
      StepButton(
        R.drawable.trainer_decrease,
        R.string.trainer_decrease,
        state.weight > state.minWeight,
        outerStart = true,
        outerEnd = false,
        repeats = true,
        modifier = Modifier.weight(1f)
      ) {
        Trainer.stepWeight(-1)
      }
      StepButton(
        R.drawable.trainer_increase,
        R.string.trainer_increase,
        state.weight < state.maxWeight,
        outerStart = false,
        outerEnd = false,
        repeats = true,
        modifier = Modifier.weight(1f)
      ) {
        Trainer.stepWeight(1)
      }
      StepButton(
        R.drawable.trainer_swap,
        switchLabel,
        enabled = true,
        outerStart = false,
        outerEnd = true,
        repeats = false,
        modifier = Modifier.width(64.dp)
      ) {
        Trainer.setWeightView(state.weightView.other)
      }
    }
  }
}

/**
 * The weight both ways at once, each cable's above the total; the selected reading is large, and
 * choosing the other springs their sizes and colours across, as in the app.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Readings(state: TrainerState) {
  val context = LocalContext.current
  val typography = MaterialTheme.typography
  val colors = MaterialTheme.colorScheme

  WeightView.entries.forEach { view ->
    val large by animateFloatAsState(
      if (view == state.weightView) 1f else 0f,
      MaterialTheme.motionScheme.defaultSpatialSpec(),
      label = "reading-${view.id}"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        formatWeight(state.shownWeight(view)),
        style = lerp(typography.titleSmall, typography.displaySmall, large),
        color = lerp(colors.onSurfaceVariant, colors.onSurface, large.coerceIn(0f, 1f)),
        modifier = Modifier.alignByBaseline()
      )
      Text(
        state.viewUnit(context, view),
        style = lerp(typography.bodySmall, typography.titleSmall, large),
        color = colors.onSurfaceVariant,
        modifier = Modifier.alignByBaseline()
      )
    }
  }
}

/**
 * One of the buttons below the weight card: square on top against the card and round at the
 * row's ends, springing its inner corners round when pressed, as in the app. A weight button
 * moves one step on a tap and keeps stepping while held.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StepButton(
  icon: Int,
  label: Int,
  enabled: Boolean,
  outerStart: Boolean,
  outerEnd: Boolean,
  repeats: Boolean,
  modifier: Modifier,
  onStep: () -> Unit
) {
  val colors = MaterialTheme.colorScheme
  val pressScope = rememberCoroutineScope()
  val interaction = remember(pressScope) { PressPulseInteractionSource(pressScope) }
  val pressed by interaction.collectIsPressedAsState()
  val step by rememberUpdatedState(onStep)
  // The release after a hold would otherwise count as one more tap.
  val held = remember { booleanArrayOf(false) }
  val inner by animateDpAsState(
    if (pressed) ROUND else 8.dp,
    MaterialTheme.motionScheme.fastSpatialSpec(),
    label = "step-inner-corner"
  )
  val description = stringResource(label)

  LaunchedEffect(pressed, repeats) {
    if (!pressed || !repeats) return@LaunchedEffect
    held[0] = false
    delay(400)
    held[0] = true
    while (true) {
      step()
      delay(100)
    }
  }

  Surface(
    onClick = {
      interaction.pulseIfIdle()
      if (!held[0]) step()
      held[0] = false
    },
    enabled = enabled,
    shape = RoundedCornerShape(
      topStart = 0.dp,
      topEnd = 0.dp,
      bottomStart = if (outerStart) ROUND else inner,
      bottomEnd = if (outerEnd) ROUND else inner
    ),
    color = if (enabled) colors.secondaryContainer else colors.onSurface.copy(alpha = 0.12f),
    contentColor = if (enabled) colors.onSecondaryContainer else colors.onSurface.copy(alpha = 0.38f),
    interactionSource = interaction,
    modifier = modifier
      .fillMaxHeight()
      .semantics {
        contentDescription = description
        role = Role.Button
      }
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(painterResource(icon), contentDescription = null)
    }
  }
}

/**
 * The app's main action in small: a large filled button whose corners squeeze when pressed, its
 * colour springing between primary and the stop colour and its label swapping with a scale.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainButton(label: String, stop: Boolean = false, onPress: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val motion = MaterialTheme.motionScheme
  val pressScope = rememberCoroutineScope()
  val interaction = remember(pressScope) { PressPulseInteractionSource(pressScope) }
  val pressed by interaction.collectIsPressedAsState()
  val corner by animateDpAsState(if (pressed) 14.dp else MAIN_HEIGHT / 2, motion.fastSpatialSpec(), label = "main-corner")
  val container by animateColorAsState(if (stop) colors.error else colors.primary, motion.defaultEffectsSpec(), label = "main-container")
  val content by animateColorAsState(if (stop) colors.onError else colors.onPrimary, motion.defaultEffectsSpec(), label = "main-content")

  Surface(
    onClick = {
      interaction.pulseIfIdle()
      onPress()
    },
    shape = RoundedCornerShape(corner),
    color = container,
    contentColor = content,
    interactionSource = interaction,
    modifier = Modifier
      .fillMaxWidth()
      .height(MAIN_HEIGHT)
      .clearAndSetSemantics {
        contentDescription = label
        role = Role.Button
        onClick { onPress(); true }
      }
  ) {
    Box(contentAlignment = Alignment.Center) {
      AnimatedContent(
        targetState = label,
        transitionSpec = {
          (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.8f)) togetherWith
            (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.8f))
        },
        label = "main-label"
      ) {
        Text(it, style = MaterialTheme.typography.titleLarge, color = Color.Unspecified)
      }
    }
  }
}

private val PANEL_CORNER = 28.dp
private val BUTTON_HEIGHT = 48.dp
private val MAIN_HEIGHT = 64.dp

/** Half the buttons' height, so their ends are round. */
private val ROUND = BUTTON_HEIGHT / 2
private val MODES_PADDING = 6.dp

/** A pressed mode button's share of the row, against its share at rest, as in the app. */
private const val PRESSED_SHARE = 0.8f

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Bubble(state: TrainerState, onMove: (Float, Float) -> Unit, onExpand: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val motion = MaterialTheme.motionScheme
  val weight = if (state.connected) formatWeight(state.shownWeight()) else "–"
  val description = stringResource(R.string.trainer_expand)
  // Filled while the resistance is on; the colours ease across as it starts and stops, as the
  // panel's main button does.
  val container by animateColorAsState(
    if (state.running) colors.primary else colors.surfaceContainerHighest,
    motion.defaultEffectsSpec(),
    label = "bubble-container"
  )
  val content by animateColorAsState(
    if (state.running) colors.onPrimary else colors.onSurface,
    motion.defaultEffectsSpec(),
    label = "bubble-content"
  )

  Surface(
    shape = CircleShape,
    color = container,
    contentColor = content,
    shadowElevation = 8.dp,
    modifier = Modifier
      .size(64.dp)
      .dragToMove(onMove, onTap = onExpand)
      .semantics {
        contentDescription = description
        onClick { onExpand(); true }
      }
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(weight, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
  }
}

/**
 * Moves the window with the finger. It reads raw screen positions: positions relative to the
 * window shift as the window moves, which would make the drag lag behind and jitter.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.dragToMove(onMove: (Float, Float) -> Unit, onTap: (() -> Unit)? = null): Modifier {
  val slop = LocalViewConfiguration.current.touchSlop
  // [downX, downY, lastX, lastY, dragging]
  val track = remember { FloatArray(5) }

  return pointerInteropFilter { event ->
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        track[0] = event.rawX
        track[1] = event.rawY
        track[2] = event.rawX
        track[3] = event.rawY
        track[4] = 0f
      }
      MotionEvent.ACTION_MOVE -> {
        if (track[4] == 0f && hypot(event.rawX - track[0], event.rawY - track[1]) > slop) track[4] = 1f
        if (track[4] == 1f) {
          onMove(event.rawX - track[2], event.rawY - track[3])
          track[2] = event.rawX
          track[3] = event.rawY
        }
      }
      MotionEvent.ACTION_UP -> if (track[4] == 0f) onTap?.invoke()
    }
    true
  }
}
