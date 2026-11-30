package expo.modules.trainer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutTest {
  private fun live(left: Int, right: Int, leftRope: Int = 3, rightRope: Int = 3, running: Boolean = true) =
    Reply.Live(running, Mode.STANDARD, 8.0, 0, Handle(reps = left, rope = leftRope), Handle(reps = right, rope = rightRope))

  @Test
  fun countsFromWhereTheTrainersCountStoodWhenTheSetBegan() {
    val counter = RepCounter()
    assertFalse(counter.update(live(17, 17), 0))
    assertEquals(WorkoutState(), counter.state)

    assertTrue(counter.update(live(18, 17), 3000))
    assertEquals(1, counter.state.reps)
    assertEquals(1, counter.state.left.reps)
    assertEquals(0, counter.state.right.reps)
  }

  @Test
  fun countsBothHandlesFinishingTogetherOnce() {
    val counter = RepCounter()
    counter.update(live(0, 0), 0)
    // In the same reply.
    assertTrue(counter.update(live(1, 1), 3000))
    assertEquals(1, counter.state.reps)
    // In the next reply: still the same rep, and no second sound.
    assertTrue(counter.update(live(2, 1), 6000))
    assertFalse(counter.update(live(2, 2), 6300))
    assertEquals(2, counter.state.reps)
    assertEquals(2, counter.state.left.reps)
    assertEquals(2, counter.state.right.reps)
  }

  @Test
  fun countsHandlesPulledInTurnSeparately() {
    val counter = RepCounter()
    counter.update(live(0, 0), 0)
    assertTrue(counter.update(live(1, 0), 2000))
    assertTrue(counter.update(live(1, 1), 3600))
    assertTrue(counter.update(live(2, 1), 5200))
    assertEquals(3, counter.state.reps)
  }

  @Test
  fun aSecondRepOnTheSameHandleIsNeverMerged() {
    val counter = RepCounter()
    counter.update(live(0, 0), 0)
    assertTrue(counter.update(live(1, 0), 1000))
    assertTrue(counter.update(live(2, 0), 1300))
    assertEquals(2, counter.state.reps)
  }

  @Test
  fun ignoresCableMovesWhileReleased() {
    val counter = RepCounter()
    counter.update(live(5, 5), 0)
    counter.update(live(6, 6), 3000)
    assertFalse(counter.update(live(8, 7, running = false), 6000))
    assertEquals(1, counter.state.reps)
    assertEquals(1, counter.state.left.reps)
    // Engaged again, counting carries on from the held count.
    assertTrue(counter.update(live(9, 7), 9000))
    assertEquals(2, counter.state.left.reps)
  }

  @Test
  fun startsOverWhenTheTrainerResetsItsCount() {
    val counter = RepCounter()
    counter.update(live(30, 30), 0)
    counter.update(live(31, 31), 3000)
    assertFalse(counter.update(live(0, 0), 6000))
    assertEquals(0, counter.state.left.reps)
    assertTrue(counter.update(live(1, 1), 9000))
    assertEquals(1, counter.state.left.reps)
    assertEquals(2, counter.state.reps)
  }

  @Test
  fun aNewSetStartsAtZero() {
    val counter = RepCounter()
    counter.update(live(0, 0), 0)
    counter.update(live(4, 4), 3000)
    counter.startSet()
    assertEquals(WorkoutState(), counter.state)
    counter.update(live(4, 4), 6000)
    counter.update(live(5, 4), 9000)
    assertEquals(1, counter.state.reps)
  }

  @Test
  fun scalesPositionsToTheFurthestPullSeen() {
    val counter = RepCounter()
    counter.update(live(0, 0), 0)
    counter.update(live(0, 0, leftRope = 1003, rightRope = 503), 300)
    assertEquals(1.0, counter.state.left.position, 1e-9)
    assertEquals(0.5, counter.state.right.position, 1e-9)
    counter.update(live(0, 0, leftRope = 503, rightRope = 3), 600)
    assertEquals(0.5, counter.state.left.position, 1e-9)
    assertEquals(0.0, counter.state.right.position, 1e-9)
  }

  @Test
  fun marksHowFarEachHandlesLastRepWent() {
    val counter = RepCounter()
    counter.update(live(0, 0), 0)
    counter.update(live(0, 0, leftRope = 1003, rightRope = 903), 300)
    assertEquals(0.0, counter.state.left.lastRep, 1e-9)
    counter.update(live(1, 1, leftRope = 3, rightRope = 3), 600)
    assertEquals(1.0, counter.state.left.lastRep, 1e-9)
    assertEquals(0.9, counter.state.right.lastRep, 1e-9)

    // A shorter rep on the right moves its mark down; the left's stays until its next rep.
    counter.update(live(1, 1, leftRope = 803, rightRope = 503), 3000)
    counter.update(live(1, 2, leftRope = 403, rightRope = 3), 3300)
    assertEquals(1.0, counter.state.left.lastRep, 1e-9)
    assertEquals(0.5, counter.state.right.lastRep, 1e-9)
    counter.update(live(2, 2, leftRope = 3), 4500)
    assertEquals(0.8, counter.state.left.lastRep, 1e-9)

    // Pulls while released don't count towards the next rep's height.
    counter.update(live(2, 2, leftRope = 1003, running = false), 6000)
    counter.update(live(2, 2, leftRope = 3), 6300)
    counter.update(live(2, 2, leftRope = 603), 6600)
    counter.update(live(3, 2, leftRope = 3), 6900)
    assertEquals(0.6, counter.state.left.lastRep, 1e-9)

    // A new set has no last rep yet.
    counter.startSet()
    assertEquals(0.0, counter.state.left.lastRep, 1e-9)
  }

  @Test
  fun aNudgedCableDoesNotFillTheMeter() {
    val counter = RepCounter()
    counter.update(live(0, 0), 0)
    counter.update(live(0, 0, leftRope = 53), 300)
    assertEquals(50.0 / RepCounter.MIN_SPAN, counter.state.left.position, 1e-9)
  }

  @Test
  fun keepsFinishedSetsWithReps() {
    val log = SetLog()
    val set = WorkoutState(reps = 6, left = HandleProgress(reps = 6), right = HandleProgress(reps = 5))
    log.begin(1_000)
    assertTrue(log.end(set, Mode.CHAIN, 12.5, false, 46_000))
    assertEquals(listOf(SetRecord(6, 6, 5, Mode.CHAIN, 12.5, false, 1_000, 46_000)), log.records)

    // Engaged and released without a rep: nothing to keep.
    log.begin(50_000)
    assertFalse(log.end(WorkoutState(), Mode.CHAIN, 12.5, false, 52_000))
    assertEquals(1, log.records.size)

    log.clear()
    assertEquals(emptyList<SetRecord>(), log.records)
  }

  @Test
  fun aSetEndedWithoutABeginningIsTimedFromItsEnd() {
    val log = SetLog()
    log.end(WorkoutState(reps = 1), Mode.STANDARD, 6.0, true, 9_000)
    assertEquals(9_000, log.records.single().startedAt)
    assertEquals("lb", log.records.single().toMap()["unit"])
  }
}
