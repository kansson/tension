package expo.modules.trainer

import kotlin.math.abs
import kotlin.math.roundToInt

/** One handle in the set under way, as the trainer screen shows it. */
data class HandleProgress(
  val reps: Int = 0,
  /** How far the cable is out now: 0 at rest, 1 at the furthest pull seen since connecting. */
  val position: Double = 0.0,
  /** How far the cable went in the handle's last rep, on the same scale; 0 before the first. */
  val lastRep: Double = 0.0
) {
  fun toMap(): Map<String, Any?> = mapOf("reps" to reps, "position" to position, "lastRep" to lastRep)
}

/** The set under way. [reps] counts once when both handles finish a rep together. */
data class WorkoutState(
  val reps: Int = 0,
  val left: HandleProgress = HandleProgress(),
  val right: HandleProgress = HandleProgress()
) {
  fun toMap(): Map<String, Any?> = mapOf("reps" to reps, "left" to left.toMap(), "right" to right.toMap())
}

/**
 * Counts a set's reps from how far each cable is out. The trainer keeps its own count, but it adds
 * a rep each time a cable winds back in, which is the bottom of a squat started standing, and it
 * counts small moves, such as shifting the feet, as reps. As in VT Fit, reps only count while the
 * resistance is on: moving a released cable, to set up or put the handles away, does not.
 *
 * Each handle's reps start and end at its home: where the cable is first held still in the set,
 * off the base, or, if it never stops, where it first turns back. The first real move away from
 * home sets which way the reps go: out for a curl or a row, in for a squat started standing. A rep
 * counts when the cable comes back most of the way home from a move of at least [MIN_TRAVEL], and
 * of at least [RELATIVE_TRAVEL] of the handle's last rep, so a short last rep counts but adjusting
 * does not. Home follows the handle between reps; held still long enough before the set's first
 * rep, it moves there, as that was getting into position. Reps that keep turning back short of home
 * move it to where they turn. Putting a handle down on the base drops the rep under way, and the
 * next starts where it is picked up to.
 *
 * Both handles pulled together, as in a row, finish their reps in the same moment, so a rep on
 * one handle shortly after one on the other counts as the same rep. Pulled in turn, as in
 * alternating curls, each handle's rep counts. The set's count is what the rep sound plays for.
 *
 * Positions are scaled to the furthest pull seen since connecting, as the rope's unit is unknown.
 * Each handle also keeps where its last rep turned, to measure the next one against.
 */
class RepCounter {
  private class Side {
    var reps = 0
    var rest = Int.MAX_VALUE
    var rope = 0

    /** False until the set's first live data with the resistance on, and again after a release. */
    var tracking = false

    /** Where the handle's reps start and end; null while it is on the base or being picked up. */
    var home: Int? = null

    /** Where the cable was when the reps began to be followed, and the furthest from there since. */
    var origin = 0
    var peak = 0

    /** Which way the reps go from home: 1 pulls the cable out, -1 lets it in, 0 not known yet. */
    var direction = 0

    /** Whether a rep has counted since the handle was taken up. */
    var settled = false

    /** Whether the rep under way has gone far enough to count when it comes back. */
    var away = false

    /** Where the rep under way turned: the furthest it has gone from home. */
    var turn = 0

    /** The nearest home the rep under way has come back since it turned. */
    var back = 0

    /** How far from home the last counted rep turned; 0 before the set's first. */
    var lastTravel = 0

    /** Where the last counted rep turned; null before the set's first. */
    var lastTurn: Int? = null

    /** Where the cable has stayed, within [STILL], since [stillSince]. */
    var stillAt = 0
    var stillSince = 0L
  }

  private val left = Side()
  private val right = Side()
  private var total = 0

  /** The longest pull seen since connecting, from rest, on either handle. */
  private var span = MIN_SPAN

  /** When the last rep counted, and which handles have finished it. */
  private var lastRepAt: Long? = null
  private val lastRepSides = mutableSetOf<Side>()

  var state = WorkoutState()
    private set

  /** Forgets everything, as for a new connection. */
  fun clear() {
    for (side in listOf(left, right)) {
      side.rest = Int.MAX_VALUE
      side.rope = 0
    }
    span = MIN_SPAN
    startSet()
  }

  /** Starts counting a new set from the trainer's next live data. */
  fun startSet() {
    for (side in listOf(left, right)) {
      side.reps = 0
      side.tracking = false
      side.lastTravel = 0
      side.lastTurn = null
    }
    total = 0
    lastRepAt = null
    lastRepSides.clear()
    state = snapshot()
  }

  /** Takes in live data at [now] ms; returns true when a new rep counted, to play its sound. */
  fun update(live: Reply.Live, now: Long): Boolean {
    var counted = false
    for ((side, handle) in listOf(left to live.left, right to live.right)) {
      side.rope = handle.rope
      side.rest = minOf(side.rest, handle.rope)
      span = maxOf(span, handle.rope - side.rest)
      // Released, the set's count holds, and the reps start over from where the handle is next.
      if (!live.running) {
        side.tracking = false
        continue
      }
      if (!side.follow(handle.rope, now)) continue
      side.reps += 1
      // The other handle finishing the same rep: no new rep, and no second sound.
      val sameRep = lastRepAt?.let { now - it <= SAME_REP_MS } == true
      if (sameRep && side !in lastRepSides) {
        lastRepSides += side
        continue
      }
      total += 1
      lastRepAt = now
      lastRepSides.clear()
      lastRepSides += side
      counted = true
    }
    state = snapshot()
    return counted
  }

  /** Follows the cable to [rope] at [now]; returns true when it finished a rep. */
  private fun Side.follow(rope: Int, now: Long): Boolean {
    if (!tracking || rope <= DOCKED) {
      // A new set, or the handle put down on the base: home is found again.
      tracking = true
      home = null
      origin = rope
      peak = rope
      direction = 0
      settled = false
      away = false
      stillAt = rope
      stillSince = now
      return false
    }
    if (abs(rope - stillAt) > STILL) {
      stillAt = rope
      stillSince = now
    }
    val stillFor = now - stillSince
    val start = home ?: run {
      // Home is where the cable is first held still, or, if it does not stop, where it turns back.
      if (abs(rope - origin) > abs(peak - origin)) peak = rope
      when {
        stillFor >= STILL_MS -> rope
        abs(peak - origin) >= MIN_TRAVEL && abs(peak - rope) >= TURN -> peak
        else -> return false
      }.also { home = it }
    }
    // Held still between reps, home moves there. Held long before the first rep, the handle was
    // being brought into position, wherever it is.
    if ((!away && stillFor >= STILL_MS) || (!settled && stillFor >= SETUP_MS)) {
      home = rope
      if (!settled) direction = 0
      away = false
      return false
    }
    if (direction == 0) {
      if (abs(rope - start) < MIN_TRAVEL) return false
      direction = if (rope > start) 1 else -1
    }
    val travel = (rope - start) * direction
    if (!away) {
      if (travel < 0) {
        // Further home than before, such as standing taller: home follows.
        home = rope
      } else if (travel >= maxOf(MIN_TRAVEL, (lastTravel * RELATIVE_TRAVEL).roundToInt())) {
        away = true
        turn = rope
        back = rope
      }
      return false
    }
    if ((rope - turn) * direction > 0) {
      turn = rope
      back = rope
    } else if ((rope - back) * direction < 0) {
      back = rope
    }
    val reach = (turn - start) * direction
    if (travel > reach * RETURN) {
      // Back part of the way and out again: the reps turn short of home, which moves there.
      if ((turn - back) * direction >= MIN_TRAVEL && (rope - back) * direction >= TURN) {
        home = back
        away = false
      }
      return false
    }
    // Most of the way home: the rep is done. Home follows on as the handle settles.
    away = false
    settled = true
    lastTravel = reach
    lastTurn = turn
    home = rope
    return true
  }

  private fun snapshot() = WorkoutState(total, progress(left), progress(right))

  private fun progress(side: Side): HandleProgress {
    if (side.rest == Int.MAX_VALUE) return HandleProgress(side.reps)
    fun scaled(rope: Int) = ((rope - side.rest).toDouble() / span).coerceIn(0.0, 1.0)
    return HandleProgress(side.reps, scaled(side.rope), side.lastTurn?.let { scaled(it) } ?: 0.0)
  }

  companion object {
    /**
     * Rep ends on the two handles further apart than this are separate reps, as in VT Fit. Live data
     * comes every 300 ms, so handles moving together land in the same or the next reply.
     */
    const val SAME_REP_MS = 900L

    /** The smallest span the meters show, likely 20 cm, so a cable nudged at rest does not fill one. */
    const val MIN_SPAN = 200

    /** The shortest move that is a rep, likely 15 cm: anything less is adjusting. */
    const val MIN_TRAVEL = 150

    /** A rep goes at least this share of the handle's last one, so a short last rep still counts. */
    const val RELATIVE_TRAVEL = 0.4

    /** A rep is done once the cable is back within this share of its move from home. */
    const val RETURN = 0.25

    /** A cable this far out or less, likely 5 cm, is on the base: the handle is put down. */
    const val DOCKED = 50

    /** A cable that stays within this, likely 3 cm, is held still. */
    const val STILL = 30

    /** Held still this long, the handle is at home: brought into position, or between reps. */
    const val STILL_MS = 600L

    /** Held still this long before the set's first rep, the handle was being brought into position. */
    const val SETUP_MS = 1500L

    /** A cable that comes back this far, likely 5 cm, has turned. */
    const val TURN = 50
  }
}

/** A finished set. The weight is one cable's, in the trainer's unit; the times are epoch ms. */
data class SetRecord(
  val reps: Int,
  val left: Int,
  val right: Int,
  val mode: Mode,
  val weight: Double,
  val pounds: Boolean,
  val startedAt: Long,
  val endedAt: Long
) {
  fun toMap(): Map<String, Any?> = mapOf(
    "reps" to reps,
    "left" to left,
    "right" to right,
    "mode" to mode.id,
    "weight" to weight,
    "unit" to if (pounds) "lb" else "kg",
    "startedAt" to startedAt.toDouble(),
    "endedAt" to endedAt.toDouble()
  )
}

/**
 * The sets finished while connected, oldest first. Nothing is kept between connections. A set
 * with no reps, such as engaging and releasing without a pull, is not kept.
 */
class SetLog {
  var records: List<SetRecord> = emptyList()
    private set

  private var startedAt: Long? = null

  fun clear() {
    records = emptyList()
    startedAt = null
  }

  /** A set began at [now]. */
  fun begin(now: Long) {
    startedAt = now
  }

  /** Ends the set under way at [now]; returns true when it had reps and was kept. */
  fun end(set: WorkoutState, mode: Mode, weight: Double, pounds: Boolean, now: Long): Boolean {
    val began = startedAt ?: now
    startedAt = null
    if (set.reps == 0) return false
    records = records + SetRecord(set.reps, set.left.reps, set.right.reps, mode, weight, pounds, began, now)
    return true
  }
}
