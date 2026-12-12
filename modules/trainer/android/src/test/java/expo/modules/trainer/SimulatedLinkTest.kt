package expo.modules.trainer

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class SimulatedLinkTest {
  @Test
  fun theScriptedLifterDoesFifteenRepsARound() {
    // The set's first live data comes at any point of the pick-up, and replies arrive unevenly.
    for (offset in listOf(0L, 150L, 300L, 450L)) {
      val counter = RepCounter()
      val random = Random(offset)
      var now = offset
      while (now / 1000.0 < SimulatedLink.SCRIPT_S) {
        val t = now / 1000.0
        val left = Handle(rope = SimulatedLink.ropeAt(0, t))
        val right = Handle(rope = SimulatedLink.ropeAt(1, t))
        counter.update(Reply.Live(true, Mode.STANDARD, 8.0, 0, left, right), now)
        now += 250 + random.nextLong(200)
      }
      // Five rows, three in turn on each handle, and four squats.
      assertEquals("from $offset ms", 15, counter.state.reps)
      assertEquals("from $offset ms", 12, counter.state.left.reps)
      assertEquals("from $offset ms", 12, counter.state.right.reps)
    }
  }
}
