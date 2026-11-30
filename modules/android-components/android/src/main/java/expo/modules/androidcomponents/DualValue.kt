package expo.modules.androidcomponents

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.lerp
import androidx.compose.ui.unit.dp
import expo.modules.kotlin.views.ComposeProps
import expo.modules.kotlin.views.FunctionalComposableScope
import expo.modules.kotlin.views.OptimizedComposeProps

@OptimizedComposeProps
data class DualValueProps(
  val amounts: List<String> = emptyList(),
  val units: List<String> = emptyList(),
  // The reading shown large; the others are small below and above it.
  val selected: Int = 0,
  // Set after a reading's amount in its unit's style, such as the weight actually used: "(*16)".
  val annotations: List<String> = emptyList()
) : ComposeProps

/**
 * One value read two ways, such as a weight for each cable and in total, stacked and centred. The
 * selected reading is large and the other small; choosing the other springs their sizes and
 * colours across.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FunctionalComposableScope.DualValueContent(props: DualValueProps) {
  val typography = MaterialTheme.typography
  val colors = MaterialTheme.colorScheme

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    props.amounts.forEachIndexed { index, amount ->
      val chosen = index == props.selected
      val large by animateFloatAsState(
        if (chosen) 1f else 0f,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "dual-value-$index"
      )
      val fade = large.coerceIn(0f, 1f)

      val small = lerp(typography.bodyMedium, typography.titleMedium, large)

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          amount,
          style = lerp(typography.titleMedium, typography.displayMedium, large),
          color = lerp(colors.onSurfaceVariant, colors.onSurface, fade),
          modifier = Modifier.alignByBaseline()
        )
        props.annotations.getOrNull(index)?.takeIf { it.isNotEmpty() }?.let { annotation ->
          Text(annotation, style = small, color = colors.onSurfaceVariant, modifier = Modifier.alignByBaseline())
        }
        Text(
          props.units.getOrElse(index) { "" },
          style = small,
          color = colors.onSurfaceVariant,
          modifier = Modifier.alignByBaseline()
        )
      }
    }
  }
}
