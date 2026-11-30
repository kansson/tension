package expo.modules.androidcomponents

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import expo.modules.kotlin.views.ComposeProps
import expo.modules.kotlin.views.FunctionalComposableScope
import expo.modules.kotlin.views.OptimizedComposeProps
import expo.modules.ui.UIComposableScope
import expo.modules.ui.findChildSlotView
import expo.modules.ui.renderSlot
import kotlin.math.roundToInt

@OptimizedComposeProps
data class HandleMetersProps(
  // The reps of the set, counted once when both handles finish one together.
  val total: Int = 0,
  // Below the total, such as "reps".
  val totalLabel: String = "",
  // Spoken for the total, such as "12 reps in this set".
  val totalDescription: String = "",
  // One entry per handle, left then right.
  val labels: List<String> = emptyList(),
  val reps: List<Int> = emptyList(),
  val repsLabels: List<String> = emptyList(),
  val descriptions: List<String> = emptyList(),
  // How far each cable is out now, 0 at rest and 1 at the furthest pull seen.
  val positions: List<Float> = emptyList(),
  // How far each cable went in its last rep, on the same scale; 0 before the first.
  val lastReps: List<Float> = emptyList(),
  // A button at the end of the count's card, such as starting a new set; none when empty. Its
  // icon comes from the slot `actionIcon`.
  val actionLabel: String = ""
) : ComposeProps

/**
 * The reps of a set as they happen: the set's count large on top, and a meter for each handle
 * below that fills as its cable is pulled out, marks how far its last rep went, and counts that
 * handle's reps. A new rep pops the count and flashes its meter, and its mark glides to its height.
 * The count's card can hold one button at its end.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FunctionalComposableScope.HandleMetersContent(props: HandleMetersProps, onAction: () -> Unit) {
  // Registers this scope so an icon slot that changes after the first composition recomposes.
  Children(UIComposableScope(), filter = { false })
  val actionIcon = findChildSlotView(view, "actionIcon")
  val colors = MaterialTheme.colorScheme

  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(28.dp))
        .background(colors.surfaceContainerHigh)
        .padding(vertical = 20.dp),
      contentAlignment = Alignment.Center
    ) {
      Column(
        modifier = Modifier.clearAndSetSemantics { contentDescription = props.totalDescription },
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        RepCount(props.total, MaterialTheme.typography.displayLarge, colors.onSurface)
        Text(props.totalLabel, style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
      }
      // The count stays centred in the card; the button sits at the end, beside it.
      if (props.actionLabel.isNotEmpty()) {
        FilledTonalIconButton(
          onClick = onAction,
          modifier = Modifier
            .align(Alignment.CenterEnd)
            .padding(end = 20.dp)
            .size(56.dp)
            .semantics { contentDescription = props.actionLabel }
        ) {
          actionIcon?.renderSlot()
        }
      }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      props.labels.forEachIndexed { index, label ->
        HandleMeter(
          label = label,
          reps = props.reps.getOrElse(index) { 0 },
          repsLabel = props.repsLabels.getOrElse(index) { "" },
          description = props.descriptions.getOrElse(index) { label },
          position = props.positions.getOrElse(index) { 0f },
          lastRep = props.lastReps.getOrElse(index) { 0f },
          accent = colors.primary,
          modifier = Modifier.weight(1f)
        )
      }
    }
  }
}

/** A count that rolls up to its new value with a spring, and down again when it resets. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RepCount(value: Int, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
  val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
  AnimatedContent(
    targetState = value,
    transitionSpec = {
      val up = targetState > initialState
      (slideInVertically(spatial) { if (up) it else -it } + fadeIn()) togetherWith
        (slideOutVertically(spatial) { if (up) -it else it } + fadeOut())
    },
    modifier = modifier,
    label = "rep-count"
  ) { shown ->
    Text(shown.toString(), style = style, color = color)
  }
}

@Composable
private fun HandleMeter(
  label: String,
  reps: Int,
  repsLabel: String,
  description: String,
  position: Float,
  lastRep: Float,
  accent: Color,
  modifier: Modifier
) {
  val colors = MaterialTheme.colorScheme
  // Live data arrives about three times a second; a soft spring turns the steps into a pull.
  val shownPosition by animateFloatAsState(
    position.coerceIn(0f, 1f),
    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
    label = "handle-position"
  )
  // The mark of the last rep's reach glides from one rep's height to the next. It fades in where
  // the first rep ended, rather than rising from the floor, and out in place as a set starts over.
  val mark = remember { Animatable(lastRep.coerceIn(0f, 1f)) }
  val markAlpha by animateFloatAsState(if (lastRep > 0f) 1f else 0f, tween(MARK_FADE_MS), label = "handle-mark")
  LaunchedEffect(lastRep) {
    val reach = lastRep.coerceIn(0f, 1f)
    if (reach <= 0f) return@LaunchedEffect
    if (markAlpha == 0f) mark.snapTo(reach) else mark.animateTo(reach, tween(MARK_MOVE_MS, easing = FastOutSlowInEasing))
  }

  // 1 the moment a rep lands, fading to 0: it flashes the meter and pops the count.
  val pulse = remember { Animatable(0f) }
  var counted by remember { mutableIntStateOf(reps) }
  LaunchedEffect(reps) {
    if (reps > counted) {
      pulse.snapTo(1f)
      pulse.animateTo(0f, tween(durationMillis = 700))
    }
    counted = reps
  }

  val track = colors.surfaceContainerHighest
  val marker = colors.onSurfaceVariant

  Column(
    modifier = modifier
      .clip(RoundedCornerShape(28.dp))
      .background(colors.surfaceContainerHigh)
      .padding(16.dp)
      .clearAndSetSemantics { contentDescription = description },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Text(
      label,
      style = MaterialTheme.typography.titleSmall,
      color = colors.onSurfaceVariant,
      modifier = Modifier.fillMaxWidth()
    )
    Spacer(
      Modifier.fillMaxWidth().height(220.dp).drawWithCache {
        val outerRadius = 20.dp.toPx()
        val inset = 6.dp.toPx()
        val innerRadius = CornerRadius((outerRadius - inset).coerceAtLeast(0f))
        val room = size.height - inset * 2
        val width = size.width - inset * 2
        val inner = Path().apply {
          addRoundRect(RoundRect(Rect(Offset(inset, inset), Size(width, room)), innerRadius))
        }
        val level = Path()
        // Whole dashes from one end of the mark to the other: as many as fit at about the wanted
        // gap, with the gap then set so the last dash ends where the line does.
        val markStart = inset * 2
        val markLength = size.width - markStart * 2
        val dash = 8.dp.toPx()
        val wantedGap = 6.dp.toPx()
        val dashCount = ((markLength + wantedGap) / (dash + wantedGap)).roundToInt().coerceAtLeast(2)
        val gap = ((markLength - dashCount * dash) / (dashCount - 1)).coerceAtLeast(0f)
        val dashes = PathEffect.dashPathEffect(floatArrayOf(dash, gap))

        onDrawBehind {
          drawRoundRect(color = lerp(track, accent, 0.35f * pulse.value), cornerRadius = CornerRadius(outerRadius))
          val filled = room * shownPosition
          if (filled > 0f) {
            // The fill rises like a level in the track: the track's own shape cuts its bottom, and
            // its top corners round only as far as its height allows, flat while it is low.
            val shoulder = CornerRadius(minOf(innerRadius.x, filled))
            val top = size.height - inset - filled
            level.rewind()
            level.addRoundRect(
              RoundRect(
                rect = Rect(Offset(inset, top), Size(width, filled)),
                topLeft = shoulder,
                topRight = shoulder,
                bottomRight = CornerRadius.Zero,
                bottomLeft = CornerRadius.Zero
              )
            )
            clipPath(inner) { drawPath(level, accent) }
          }
          if (markAlpha > 0f) {
            val y = size.height - inset - room * mark.value
            drawLine(
              color = marker,
              start = Offset(markStart, y),
              end = Offset(markStart + markLength, y),
              strokeWidth = 2.dp.toPx(),
              pathEffect = dashes,
              alpha = markAlpha
            )
          }
        }
      }
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      RepCount(
        reps,
        MaterialTheme.typography.displayMedium,
        lerp(colors.onSurface, accent, pulse.value),
        Modifier.scale(1f + 0.12f * pulse.value)
      )
      Text(repsLabel, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
  }
}

private const val MARK_FADE_MS = 200
private const val MARK_MOVE_MS = 450
