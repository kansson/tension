package expo.modules.androidcomponents

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.currentRecomposeScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.views.ComposableScope
import expo.modules.kotlin.views.ComposeProps
import expo.modules.kotlin.views.ExpoComposeView
import expo.modules.kotlin.views.OptimizedComposeProps

@OptimizedComposeProps
class SheetListProps : ComposeProps

/**
 * A sheet's lazy list of connected cards, 16 dp from the edges and 2 dp apart. Scrolling it grows
 * the sheet to full height before the list itself moves.
 */
@SuppressLint("ViewConstructor")
class SheetListView(context: Context, appContext: AppContext) :
  ExpoComposeView<SheetListProps>(context, appContext) {
  override val props = SheetListProps()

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

    LazyColumn(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(2.dp),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)
    ) {
      for (index in 0..<count) {
        val child = getChildAt(index) as? ExpoComposeView<*> ?: continue
        // Keyed by view, so a card keeps its place as others arrive.
        item(key = System.identityHashCode(child)) {
          with(this@Content) {
            with(child) {
              Content()
            }
          }
        }
      }
    }
  }
}
