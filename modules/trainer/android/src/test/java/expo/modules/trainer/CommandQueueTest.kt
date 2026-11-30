package expo.modules.trainer

import expo.modules.trainer.CommandQueue.Kind.ENGAGE
import expo.modules.trainer.CommandQueue.Kind.LOAD
import expo.modules.trainer.CommandQueue.Kind.RELEASE
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class CommandQueueTest {
  private val range = WeightRange(min = 2.0, max = 75.0)

  @Test
  fun changesModeOnlyWhileReleased() {
    val queue = CommandQueue()
    queue.changeMode(Protocol.mode(Mode.CHAIN, 15.0, range), release = true, reengage = true)
    assertEquals(listOf(RELEASE, LOAD, ENGAGE), queue.kinds)

    val stopped = CommandQueue()
    stopped.changeMode(Protocol.mode(Mode.CHAIN, 15.0, range), release = false, reengage = false)
    assertEquals(listOf(LOAD), stopped.kinds)
  }

  @Test
  fun stoppingJumpsTheQueueAndCancelsWaitingEngages() {
    val queue = CommandQueue()
    queue.engage()
    queue.changeMode(Protocol.mode(Mode.CHAIN, 15.0, range), release = true, reengage = true)
    queue.release()
    assertEquals(listOf(RELEASE, LOAD), queue.kinds)
    assertArrayEquals(Protocol.resistance(false), queue.next()?.frame)
  }

  @Test
  fun aNewLoadReplacesTheOneWaiting() {
    val queue = CommandQueue()
    queue.load(Protocol.mode(Mode.STANDARD, 10.0, range))
    queue.load(Protocol.mode(Mode.STANDARD, 12.0, range))
    assertEquals(listOf(LOAD), queue.kinds)
    assertArrayEquals(Protocol.mode(Mode.STANDARD, 12.0, range), queue.next()?.frame)

    // A load behind an engage is a change while running, sent after it.
    queue.engage()
    queue.load(Protocol.mode(Mode.STANDARD, 14.0, range))
    assertEquals(listOf(ENGAGE, LOAD), queue.kinds)
  }

  @Test
  fun aRefusedCommandGoesOutFirst() {
    val queue = CommandQueue()
    queue.release()
    queue.load(Protocol.mode(Mode.STANDARD, 10.0, range))
    val release = queue.next()!!
    queue.retry(release)
    assertEquals(listOf(RELEASE, LOAD), queue.kinds)
  }
}
