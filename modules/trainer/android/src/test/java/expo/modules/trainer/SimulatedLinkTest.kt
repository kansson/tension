package expo.modules.trainer

import org.junit.Assert.assertEquals
import org.junit.Test

class SimulatedLinkTest {
  @Test
  fun theScriptedLifterDoesFifteenRepsARound() {
    val counter = RepCounter()
    var now = 0L
    while (now / 1000.0 < SimulatedLink.SCRIPT_S) {
      val t = now / 1000.0
      val left = SimulatedLink.ropeAt(0, t)
      counter.update(Reply.Live(true, Mode.STANDARD, 8.0, 0, Handle(rope = left), Handle(rope = SimulatedLink.ropeAt(1, t))), now)
      now += SimulatedLink.POLL_MS
    }
    // Five rows, three in turn on each handle, and four squats.
    assertEquals(15, counter.state.reps)
    assertEquals(12, counter.state.left.reps)
    assertEquals(12, counter.state.right.reps)
  }
}
