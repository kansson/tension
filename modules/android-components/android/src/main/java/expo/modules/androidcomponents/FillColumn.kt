package expo.modules.androidcomponents

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.currentRecomposeScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.views.ComposableScope
import expo.modules.kotlin.views.ComposeProps
import expo.modules.kotlin.views.ExpoComposeView
import expo.modules.kotlin.views.OptimizedComposeProps
import expo.modules.ui.findChildSlotView
import expo.modules.ui.isSlotView
import expo.modules.ui.renderSlot

@OptimizedComposeProps
class FillColumnProps : ComposeProps

/**
 * A screen body of cards, inset and spaced like a grouped list, whose `fill` slot takes all the
 * height left below them, down to a floor. It scrolls once the cards and the floor no longer fit,
 * and it hands every drag to the Scaffold first, so a large app bar collapses and expands above it
 * and the fill grows and shrinks with the room it leaves.
 */
@SuppressLint("ViewConstructor")
class FillColumnView(context: Context, appContext: AppContext) :
  ExpoComposeView<FillColumnProps>(context, appContext) {
  override val props = FillColumnProps()

  private val composableChildCount: MutableIntState = mutableIntStateOf(0)

  override fun onViewAdded(child: View?) {
    super.onViewAdded(child)
    composableChildCount.intValue = childCount
  }

  override fun onViewRemoved(child: View?) {
    super.onViewRemoved(child)
    composableChildCount.intValue = childCount
  }

  @Composable
  override fun ComposableScope.Content() {
    recomposeScope = currentRecomposeScope
    val count = composableChildCount.intValue
    val items = (0..<count).mapNotNull { getChildAt(it) as? ExpoComposeView<*> }.filterNot { isSlotView(it) }
    val fill = findChildSlotView(this@FillColumnView, "fill")

    BoxWithConstraints(Modifier.fillMaxSize()) {
      val viewport = constraints.maxHeight
      Layout(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        content = {
          // One box per item, so each lays out as one piece whatever it draws.
          for (item in items) {
            Box {
              with(this@Content) { with(item) { Content() } }
            }
          }
          Box(propagateMinConstraints = true) { fill?.renderSlot() }
        }
      ) { measurables, constraints ->
        val side = SIDE.roundToPx()
        val top = TOP.roundToPx()
        val bottom = BOTTOM.roundToPx()
        val gap = GAP.roundToPx()
        val width = constraints.maxWidth - side * 2
        val cards = measurables.dropLast(1).map { it.measure(Constraints(maxWidth = width)) }
        val used = cards.sumOf { it.height + gap }
        val height = maxOf(MIN_FILL.roundToPx(), viewport - top - bottom - used)
        val filler = measurables.last().measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, top + used + height + bottom) {
          var y = top
          for (card in cards) {
            card.place(side, y)
            y += card.height + gap
          }
          filler.place(side, y)
        }
      }
    }
  }

  private companion object {
    // The insets and spacing of a grouped list, so the body matches the screens around it.
    val SIDE = 16.dp
    val TOP = 20.dp
    val GAP = 20.dp
    val BOTTOM = 16.dp

    /** Below this, the body scrolls instead of squeezing the fill further. */
    val MIN_FILL = 96.dp
  }
}
