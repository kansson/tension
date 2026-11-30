package expo.modules.trainer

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
 * Counts a set's reps from live data. The trainer keeps a running count for each handle; a set
 * counts from where those stood when it began, and starts over if the trainer resets them. As in
 * VT Fit, reps only count while the resistance is on: moving a released cable, to set up or
 * put the handles away, does not.
 *
 * Both handles pulled together, as in a row, finish their reps in the same moment, so a rep on
 * one handle shortly after one on the other counts as the same rep. Pulled in turn, as in
 * alternating curls, each handle's rep counts. The set's count is what the rep sound plays for.
 *
 * Positions are scaled to the furthest pull seen since connecting, as the rope's unit is unknown.
 * Each handle also keeps how far its last rep went, to measure the next one against.
 */
class RepCounter {
  private class Side {
    /** The trainer's count when the set began; null until the next live data says. */
    var baseline: Int? = null
    var reps = 0
    var rest = Int.MAX_VALUE
    var rope = 0
    /** The furthest the cable has gone in the rep under way, while the resistance is on. */
    var repPeak = 0

    /** How far the last counted rep went; null before the set's first. */
    var lastRepPeak: Int? = null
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
      side.baseline = null
      side.reps = 0
      side.repPeak = 0
      side.lastRepPeak = null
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
      side.repPeak = if (live.running) maxOf(side.repPeak, handle.rope) else 0

      val baseline = side.baseline
      // Released, the set's count holds and the trainer's runs on underneath it.
      if (!live.running && baseline != null) {
        side.baseline = handle.reps - side.reps
        continue
      }
      // A count below where the set began means the trainer started its count over.
      if (baseline == null || handle.reps < baseline) {
        val start = if (baseline == null) handle.reps else 0
        side.baseline = start
        side.reps = handle.reps - start
        continue
      }
      val reps = handle.reps - baseline
      if (reps <= side.reps) {
        side.reps = reps
        continue
      }
      val added = reps - side.reps
      side.reps = reps
      // The rep just finished: its height is the mark for the next, which starts from here.
      side.lastRepPeak = side.repPeak
      side.repPeak = handle.rope
      // The other handle finishing the same rep: no new rep, and no second sound.
      val sameRep = lastRepAt?.let { now - it <= SAME_REP_MS } == true
      if (sameRep && side !in lastRepSides && added == 1) {
        lastRepSides += side
        continue
      }
      total += added
      lastRepAt = now
      lastRepSides.clear()
      lastRepSides += side
      counted = true
    }
    state = snapshot()
    return counted
  }

  private fun snapshot() = WorkoutState(total, progress(left), progress(right))

  private fun progress(side: Side): HandleProgress {
    if (side.rest == Int.MAX_VALUE) return HandleProgress(side.reps)
    fun scaled(rope: Int) = ((rope - side.rest).toDouble() / span).coerceIn(0.0, 1.0)
    return HandleProgress(side.reps, scaled(side.rope), side.lastRepPeak?.let { scaled(it) } ?: 0.0)
  }

  companion object {
    /**
     * Rep ends on the two handles further apart than this are separate reps, as in VT Fit. Live data
     * comes every 300 ms, so handles moving together land in the same or the next reply.
     */
    const val SAME_REP_MS = 900L

    /** The smallest span the meters show, likely 20 cm, so a cable nudged at rest does not fill one. */
    const val MIN_SPAN = 200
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
