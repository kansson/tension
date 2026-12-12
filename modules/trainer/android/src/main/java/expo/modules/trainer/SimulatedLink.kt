package expo.modules.trainer

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/** The simulated trainer's address: a valid one that no real device has. */
internal const val SIMULATED_ADDRESS = "00:00:00:00:00:00"

/**
 * A pretend P1 Max for debug builds, to try the app without a trainer, as on the emulator. It
 * answers the real protocol: device info and status as captured from the trainer, the resistance
 * and mode commands, and live data in the V6 layout. While its resistance is on, a scripted lifter
 * picks up the handles and works them: five rows together, the third short on the right, a shift
 * of the feet, three in turn on each, then puts them down and does four squats started standing,
 * over and over.
 */
internal class SimulatedLink(private val listener: Link.Listener) : Link {
  private val main = Handler(Looper.getMainLooper())
  private var closed = false
  private var running = false
  private var mode = Mode.STANDARD
  private var load = Mode.STANDARD.defaultWeight

  /** When the resistance went on, which starts the lifter's script. */
  private var engagedAt = 0L
  private val handles = listOf(SimulatedHandle(reps = 17), SimulatedHandle(reps = 17))

  override fun start() {
    main.postDelayed({ if (!closed) listener.onConnecting(NAME, SIMULATED_ADDRESS) }, 400)
    main.postDelayed({ if (!closed) listener.onReady() }, 1200)
  }

  override fun write(frame: ByteArray): Boolean {
    if (closed) return false
    val payload = Protocol.unescape(frame).let { it.copyOfRange(3, it.size - 3) }
    when {
      payload[0] == 0x01 -> reply(*DEVICE_INFO)
      payload[0] == 0x09 && payload[1] == 0x02 -> reply(*STATUS)
      payload[0] == 0x09 && payload[1] == 0x04 -> reply(*live())
      payload[0] == 0x05 -> {
        when (val command = payload[1]) {
          0x04 -> if (!running) {
            running = true
            engagedAt = SystemClock.elapsedRealtime()
          }
          0x02 -> running = false
          else -> Mode.fromCode(command)?.let {
            mode = it
            load = ((payload[2] shl 8) or payload[3]) / 10.0
          }
        }
        reply(0xD0, 0x05, payload[1], 0x00)
      }
    }
    return true
  }

  override fun close() {
    if (closed) return
    closed = true
    main.removeCallbacksAndMessages(null)
    main.post { listener.onClosed(null) }
  }

  private fun reply(vararg payload: Int) {
    val frame = Protocol.encode(*payload)
    main.postDelayed({ if (!closed) listener.onFrame(frame) }, REPLY_DELAY_MS)
  }

  private fun live(): IntArray {
    val t = if (running) (SystemClock.elapsedRealtime() - engagedAt) / 1000.0 else -1.0
    handles.forEachIndexed { index, handle -> handle.move(if (t < 0) REST else ropeAt(index, t), load) }
    val tenths = (load * 10).roundToInt()
    val state = if (running) 4 else 2
    val (left, right) = handles
    return intArrayOf(
      0x09, 0x04, state, state, mode.code, mode.code, 0x00, 0x00,
      tenths ushr 8, tenths and 0xFF, tenths ushr 8, tenths and 0xFF, 0x00, 0x31, 0x00, 0x31,
      *u16(left.reps), *u16(right.reps), left.frequency, right.frequency,
      *u16(left.rope), *u16(right.rope), *u16(left.power), *u16(right.power),
      *u16(left.speed), *u16(right.speed)
    )
  }

  /** Negative values go out in ones' complement, as the trainer sends them. */
  private fun u16(value: Int): IntArray {
    val bits = if (value < 0) (-value) xor 0xFFFF else value
    return intArrayOf((bits ushr 8) and 0xFF, bits and 0xFF)
  }

  private class SimulatedHandle(var reps: Int) {
    var rope = REST
    var speed = 0
    var power = 0
    var frequency = 0
    private var out = false
    private var turn = REST
    private var lastRepAt = 0L

    /**
     * Moves the cable to [next], counting a rep each time it winds back in, small moves too, as the
     * trainer seems to.
     */
    fun move(next: Int, load: Double) {
      speed = (next - rope) * 1000 / POLL_MS.toInt()
      // Watts for a speed in mm/s against the load in kg.
      power = (load * 9.81 * speed / 1000).roundToInt()
      rope = next
      turn = if (out) maxOf(turn, rope) else minOf(turn, rope)
      if (!out && rope > turn + TRAINER_STROKE) {
        out = true
        turn = rope
      } else if (out && rope < turn - TRAINER_STROKE) {
        out = false
        turn = rope
        reps += 1
        val now = SystemClock.elapsedRealtime()
        if (lastRepAt > 0) frequency = (60_000 / (now - lastRepAt)).toInt().coerceAtMost(255)
        lastRepAt = now
      }
    }
  }

  internal companion object {
    const val NAME = "P1 Max (simulated)"
    const val REPLY_DELAY_MS = 30L
    const val POLL_MS = 300L
    const val REST = 3
    const val HIPS = 560
    const val SHOULDERS = 1400

    /** Device info and status exactly as the tested P1 Max sent them. */
    val DEVICE_INFO = intArrayOf(0x01, 0x00, 0x1F, 0x00, 0xAC, 0x5D, 0xC3, 0x00, 0x02, 0xEE, 0x00, 0x14, 0x0A, 0x06) +
      IntArray(11)
    val STATUS = intArrayOf(0x09, 0x02, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00)

    /** The smallest move the simulated trainer counts as a rep, in mm. */
    const val TRAINER_STROKE = 30

    /** Where both cables are, in mm, [at] seconds into the script; they ease from one to the next. */
    class Key(val at: Double, val left: Int, val right: Int)

    val SCRIPT: List<Key> = buildList {
      var at = 0.0
      var left = REST
      var right = REST
      fun to(seconds: Double, l: Int = left, r: Int = right) {
        at += seconds
        left = l
        right = r
        add(Key(at, l, r))
      }
      add(Key(0.0, REST, REST))
      // Picked up to the hips, then five rows with both handles, the third short on the right.
      to(1.0, HIPS, HIPS)
      to(1.0)
      for ((l, r) in listOf(1120 to 1060, 1060 to 1010, 1150 to 860, 980 to 1000, 1100 to 1080)) {
        to(1.0, l, r)
        to(1.4, HIPS, HIPS)
        to(0.4)
      }
      // A shift of the feet, too small to be a rep.
      to(0.5, HIPS + 70, HIPS + 50)
      to(0.5, HIPS, HIPS)
      to(0.8)
      // Three in turn on each.
      repeat(3) {
        to(1.0, l = 1000)
        to(1.2, l = HIPS)
        to(1.0, r = 1040)
        to(1.2, r = HIPS)
      }
      // Put down, then picked up to the shoulders for four squats started standing.
      to(1.2, REST, REST)
      to(1.5)
      to(1.2, SHOULDERS, SHOULDERS)
      to(1.5)
      repeat(4) {
        to(1.4, 820, 830)
        to(1.2, SHOULDERS, SHOULDERS)
        to(0.6)
      }
      // Settling the handles at the shoulders, too small to be a rep.
      to(0.4, SHOULDERS + 60, SHOULDERS + 40)
      to(0.4, SHOULDERS, SHOULDERS)
      to(1.2, REST, REST)
      to(1.5)
    }
    val SCRIPT_S = SCRIPT.last().at

    fun ropeAt(side: Int, t: Double): Int {
      val at = t % SCRIPT_S
      val next = SCRIPT.indexOfFirst { it.at > at }.coerceAtLeast(1)
      val (from, to) = SCRIPT[next - 1] to SCRIPT[next]
      val progress = ((at - from.at) / (to.at - from.at)).coerceIn(0.0, 1.0)
      val eased = (1 - cos(PI * progress)) / 2
      val (start, end) = if (side == 0) from.left to to.left else from.right to to.right
      return start + ((end - start) * eased).roundToInt()
    }
  }
}
