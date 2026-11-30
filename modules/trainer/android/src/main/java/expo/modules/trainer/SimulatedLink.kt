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
 * works both handles: five reps together, the third short on the right, then three in turn on
 * each, over and over.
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
    private var lastRepAt = 0L

    /** Moves the cable to [next], counting a rep when it comes back in, as the trainer does. */
    fun move(next: Int, load: Double) {
      speed = (next - rope) * 1000 / POLL_MS.toInt()
      // Watts for a speed in mm/s against the load in kg.
      power = (load * 9.81 * speed / 1000).roundToInt()
      rope = next
      if (rope > REST + 300) out = true
      if (out && rope < REST + 100) {
        out = false
        reps += 1
        val now = SystemClock.elapsedRealtime()
        if (lastRepAt > 0) frequency = (60_000 / (now - lastRepAt)).toInt().coerceAtMost(255)
        lastRepAt = now
      }
    }
  }

  private companion object {
    const val NAME = "P1 Max (simulated)"
    const val REPLY_DELAY_MS = 30L
    const val POLL_MS = 300L
    const val REST = 3

    /** Device info and status exactly as the tested P1 Max sent them. */
    val DEVICE_INFO = intArrayOf(0x01, 0x00, 0x1F, 0x00, 0xAC, 0x5D, 0xC3, 0x00, 0x02, 0xEE, 0x00, 0x14, 0x0A, 0x06) +
      IntArray(11)
    val STATUS = intArrayOf(0x09, 0x02, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00)

    /** One pull of a cable, its reach in mm: out quickly, back in slowly. */
    class Stroke(val side: Int, val start: Double, val duration: Double, val reach: Int)

    /** Five reps with both handles, the third short on the right, then three in turn on each. */
    val SCRIPT: List<Stroke> = buildList {
      val left = listOf(1120, 1060, 1150, 980, 1100)
      val right = listOf(1060, 1010, 640, 1000, 1080)
      for (rep in 0 until 5) {
        add(Stroke(0, rep * 2.8, 2.4, left[rep]))
        add(Stroke(1, rep * 2.8, 2.4, right[rep]))
      }
      for (rep in 0 until 6) add(Stroke(rep % 2, 15.0 + rep * 1.6, 2.2, if (rep % 2 == 0) 960 else 1000))
    }
    const val SCRIPT_S = 26.6

    fun ropeAt(side: Int, t: Double): Int {
      val at = t % SCRIPT_S
      val stroke = SCRIPT.firstOrNull { it.side == side && at >= it.start && at < it.start + it.duration } ?: return REST
      val progress = (at - stroke.start) / stroke.duration
      // The first 40% pulls out, the rest lets the cable back in.
      val phase = if (progress < 0.4) progress / 0.4 * 0.5 else 0.5 + (progress - 0.4) / 0.6 * 0.5
      return REST + (stroke.reach * (1 - cos(2 * PI * phase)) / 2).roundToInt()
    }
  }
}
