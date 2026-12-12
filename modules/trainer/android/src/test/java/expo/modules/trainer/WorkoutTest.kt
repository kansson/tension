package expo.modules.trainer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutTest {
  private var now = 0L

  private fun live(leftRope: Int, rightRope: Int = leftRope, running: Boolean = true, reps: Int = 0) =
    Reply.Live(running, Mode.STANDARD, 8.0, 0, Handle(reps = reps, rope = leftRope), Handle(reps = reps, rope = rightRope))

  /** One live data reply, 300 ms after the last; returns true when it counted a rep. */
  private fun RepCounter.at(left: Int, right: Int = left, running: Boolean = true): Boolean {
    val counted = update(live(left, right, running), now)
    now += 300
    return counted
  }

  /** Both cables moving through [points] at 10 cm a reply; returns how many reps counted. */
  private fun RepCounter.move(vararg points: Int, running: Boolean = true): Int {
    var counted = 0
    for (rope in path(*points)) if (at(rope, rope, running)) counted += 1
    return counted
  }

  private fun RepCounter.hold(rope: Int, replies: Int = 3) = repeat(replies) { at(rope) }

  private fun path(vararg points: Int): List<Int> = buildList {
    add(points.first())
    for ((from, to) in points.toList().zipWithNext()) {
      val steps = maxOf(1, Math.abs(to - from) / 100)
      for (step in 1..steps) add(from + (to - from) * step / steps)
    }
  }

  @Test
  fun countsASquatStartedStandingOnceBackUp() {
    val counter = RepCounter()
    counter.hold(1400)
    // Down to the bottom: the trainer counts here, the app does not.
    assertEquals(0, counter.move(1400, 800))
    assertEquals(0, counter.state.reps)
    // Most of the way back up: the rep is done.
    assertEquals(0, counter.move(800, 1200))
    assertTrue(counter.at(1300))
    assertEquals(0, counter.move(1300, 1400))
    assertEquals(1, counter.state.reps)
    assertEquals(2, counter.move(1400, 800, 1400, 800, 1400))
    assertEquals(3, counter.state.reps)
  }

  @Test
  fun countsACurlOnceBackDown() {
    val counter = RepCounter()
    counter.hold(700)
    assertEquals(0, counter.move(700, 1300))
    assertEquals(0, counter.move(1300, 900))
    assertTrue(counter.at(800))
    assertEquals(3, counter.move(800, 700, 1300, 700, 1300, 700, 1300, 700))
    assertEquals(4, counter.state.reps)
  }

  @Test
  fun startsFromWhereTheHandlesAreTakenUpTo() {
    val counter = RepCounter()
    counter.hold(3)
    // Picked up to the shoulders, a moment to set the feet, then squats.
    assertEquals(0, counter.move(3, 1400))
    counter.hold(1400)
    assertEquals(2, counter.move(1400, 800, 1400, 800, 1400))

    // Put down and picked up to the hips for curls, which count on the way down.
    assertEquals(0, counter.move(1400, 3))
    counter.hold(3)
    assertEquals(0, counter.move(3, 700))
    counter.hold(700)
    assertEquals(0, counter.move(700, 1300))
    assertEquals(1, counter.move(1300, 700))
    assertEquals(3, counter.state.reps)
  }

  @Test
  fun startsWhereTheCableTurnsWhenPickedUpStraightIntoReps() {
    val counter = RepCounter()
    counter.hold(3)
    assertEquals(0, counter.move(3, 1400, 800))
    assertEquals(1, counter.move(800, 1400))
    assertEquals(1, counter.state.reps)
  }

  @Test
  fun startsWhereTheHandlesWereBroughtIntoPosition() {
    val counter = RepCounter()
    // Engaged bent over, then standing up and getting set before squatting.
    counter.hold(800)
    assertEquals(0, counter.move(800, 1400))
    counter.hold(1400, 6)
    assertEquals(0, counter.move(1400, 800))
    assertEquals(1, counter.move(800, 1400))
  }

  @Test
  fun startsWhereTheHandlesAreFirstHeldWhenEngagedMidMove() {
    val counter = RepCounter()
    // Engaged while still lifting the handles to the hips.
    assertEquals(0, counter.move(130, 560))
    counter.hold(560)
    assertEquals(2, counter.move(560, 1100, 560, 1100, 560))
  }

  @Test
  fun movesHomeToWhereTheRepsKeepTurning() {
    val counter = RepCounter()
    counter.hold(560)
    assertEquals(1, counter.move(560, 1100, 560))
    // A step in without stopping: the rows now turn 20 cm short of home.
    assertEquals(0, counter.move(560, 1100, 760))
    assertEquals(2, counter.move(760, 1100, 760, 1100, 760))
    assertEquals(3, counter.state.reps)
  }

  @Test
  fun adjustingDoesNotCount() {
    val counter = RepCounter()
    counter.hold(1400)
    // Shifting the feet and the grip, up to 14 cm.
    assertEquals(0, counter.move(1400, 1320, 1440, 1300, 1400, 1260, 1400))
    assertEquals(0, counter.state.reps)
    assertEquals(2, counter.move(1400, 800, 1400, 800, 1400))
    // Once the reps go 60 cm, a 20 cm move is adjusting too.
    assertEquals(0, counter.move(1400, 1200, 1400))
    assertEquals(2, counter.state.reps)
  }

  @Test
  fun countsAShortLastRep() {
    val counter = RepCounter()
    counter.hold(1400)
    assertEquals(2, counter.move(1400, 800, 1400, 800, 1400))
    assertEquals(1, counter.move(1400, 1100, 1400))
    assertEquals(3, counter.state.reps)
  }

  @Test
  fun homeFollowsTheHandleBetweenReps() {
    val counter = RepCounter()
    counter.hold(700)
    assertEquals(1, counter.move(700, 1300, 700))
    // A step back between reps: the next ones start from there.
    assertEquals(0, counter.move(700, 820))
    counter.hold(820)
    assertEquals(2, counter.move(820, 1400, 820, 1400, 820))
    assertEquals(3, counter.state.reps)
  }

  @Test
  fun puttingTheHandlesDownIsNotARep() {
    val counter = RepCounter()
    counter.hold(1400)
    assertEquals(1, counter.move(1400, 800, 1400))
    assertEquals(0, counter.move(1400, 3))
    counter.hold(3)
    assertEquals(0, counter.move(3, 1400))
    counter.hold(1400)
    assertEquals(1, counter.state.reps)
  }

  @Test
  fun countsBothHandlesFinishingTogetherOnce() {
    val counter = RepCounter()
    counter.hold(700)
    assertEquals(2, counter.move(700, 1300, 700, 1300, 700))
    assertEquals(2, counter.state.reps)
    assertEquals(2, counter.state.left.reps)
    assertEquals(2, counter.state.right.reps)

    // The right a reply behind the left: still the same rep, and no second sound.
    counter.at(1300, 1300)
    assertTrue(counter.at(800, 1000))
    assertFalse(counter.at(700, 800))
    assertEquals(3, counter.state.reps)
    assertEquals(3, counter.state.right.reps)
  }

  @Test
  fun countsHandlesPulledInTurnSeparately() {
    val counter = RepCounter()
    counter.hold(700)
    var counted = 0
    for (rope in path(700, 1300, 700)) if (counter.at(rope, 700)) counted += 1
    for (rope in path(700, 1300, 700)) if (counter.at(700, rope)) counted += 1
    for (rope in path(700, 1300, 700)) if (counter.at(rope, 700)) counted += 1
    assertEquals(3, counted)
    assertEquals(3, counter.state.reps)
    assertEquals(2, counter.state.left.reps)
    assertEquals(1, counter.state.right.reps)
  }

  @Test
  fun ignoresCableMovesWhileReleased() {
    val counter = RepCounter()
    counter.hold(700)
    assertEquals(1, counter.move(700, 1300, 700))
    assertEquals(0, counter.move(700, 1300, 700, 1300, 700, running = false))
    assertEquals(1, counter.state.reps)
    // Engaged again, counting carries on from the held count.
    counter.hold(700)
    assertEquals(1, counter.move(700, 1300, 700))
    assertEquals(2, counter.state.left.reps)
  }

  @Test
  fun ignoresTheTrainersOwnCount() {
    val counter = RepCounter()
    counter.update(live(1400, reps = 17), 0)
    assertFalse(counter.update(live(1400, reps = 18), 3000))
    assertFalse(counter.update(live(1340, reps = 19), 6000))
    assertEquals(0, counter.state.reps)
  }

  @Test
  fun aNewSetStartsAtZero() {
    val counter = RepCounter()
    counter.hold(700)
    counter.move(700, 1300, 700, 1300, 700)
    counter.startSet()
    assertEquals(0, counter.state.reps)
    assertEquals(0, counter.state.left.reps)
    assertEquals(0.0, counter.state.left.lastRep, 1e-9)
    counter.hold(700)
    assertEquals(1, counter.move(700, 1300, 700))
    assertEquals(1, counter.state.reps)
  }

  @Test
  fun scalesPositionsToTheFurthestPullSeen() {
    val counter = RepCounter()
    counter.update(live(3), 0)
    counter.update(live(1003, 503), 300)
    assertEquals(1.0, counter.state.left.position, 1e-9)
    assertEquals(0.5, counter.state.right.position, 1e-9)
    counter.update(live(503, 3), 600)
    assertEquals(0.5, counter.state.left.position, 1e-9)
    assertEquals(0.0, counter.state.right.position, 1e-9)
  }

  @Test
  fun marksWhereEachHandlesLastRepTurned() {
    val counter = RepCounter()
    counter.update(live(3), 0)
    counter.update(live(1003), 300)
    // Brought down to the hips and held while getting set.
    counter.hold(503, 6)
    assertEquals(0.0, counter.state.left.lastRep, 1e-9)
    // Curls: the mark is at the top.
    counter.move(503, 903, 503)
    assertEquals(0.9, counter.state.left.lastRep, 1e-9)
    // A shorter rep on the right moves its mark down; the left's stays until its next rep.
    for (rope in path(503, 803, 503)) counter.at(503, rope)
    assertEquals(0.9, counter.state.left.lastRep, 1e-9)
    assertEquals(0.8, counter.state.right.lastRep, 1e-9)

    // Squats: the mark is at the bottom.
    counter.move(503, 3)
    counter.hold(3)
    counter.move(3, 1003)
    counter.hold(1003)
    counter.move(1003, 403, 1003)
    assertEquals(0.4, counter.state.left.lastRep, 1e-9)

    // A new set has no last rep yet.
    counter.startSet()
    assertEquals(0.0, counter.state.left.lastRep, 1e-9)
  }

  @Test
  fun aNudgedCableDoesNotFillTheMeter() {
    val counter = RepCounter()
    counter.update(live(3), 0)
    counter.update(live(53, 3), 300)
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
