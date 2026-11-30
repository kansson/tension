package expo.modules.trainer

import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.roundToInt

/** Resistance modes. The code is the sub-command byte after 0x05; the id is what JS sees. */
enum class Mode(val code: Int, val id: String, val defaultWeight: Double) {
  STANDARD(0x06, "standard", 6.0),
  ECCENTRIC(0x08, "eccentric", 10.0),
  CHAIN(0x0A, "chain", 15.0),
  SPEED(0x0D, "speed", 20.0);

  companion object {
    fun fromCode(code: Int) = entries.firstOrNull { it.code == code }

    fun fromId(id: String) = entries.firstOrNull { it.id == id }
  }
}

/** The load range a trainer reports in its device info, in its own unit. */
data class WeightRange(val min: Double, val max: Double) {
  /** A range the app can trust: a positive minimum below the maximum. */
  val valid: Boolean
    get() = min > 0 && min < max

  operator fun contains(load: Double) = load.isFinite() && load >= min && load <= max
}

/** Where the live data fields sit, which depends on the device type and protocol version. */
enum class LiveLayout { OLD, V6, SOFT_POWER }

sealed interface Reply {
  data class DeviceInfo(
    val type: Int,
    val range: WeightRange,
    val protocolVersion: Int,
    /** Feature bit 7 clear: the trainer can switch resistance modes. */
    val modeSwitching: Boolean
  ) : Reply {
    val layout: LiveLayout?
      get() = when (type) {
        in 30..32 -> if (protocolVersion > 5) LiveLayout.V6 else LiveLayout.OLD
        33 -> LiveLayout.SOFT_POWER
        else -> null
      }

    /** Only a trainer whose live data the app can read and whose range makes sense is controlled. */
    val supported: Boolean
      get() = layout != null && range.valid
  }

  data class Status(val pounds: Boolean?) : Reply

  data class Live(
    val running: Boolean,
    val mode: Mode?,
    val load: Double,
    val fault: Int,
    val left: Handle = Handle(),
    val right: Handle = Handle()
  ) : Reply
}

/**
 * One handle's cable as live data reports it. VT Fit names these `leftCount`, `leftFrequency`,
 * `leftLength` and so on. The reps are the trainer's own running count; the units of the rest are
 * not known yet.
 */
data class Handle(
  val reps: Int = 0,
  val frequency: Int = 0,
  /** How far the cable is out, a few units at rest. VT Fit divides it by 10, likely mm to cm. */
  val rope: Int = 0,
  /** Signed: VT Fit shows it as watts. */
  val power: Int = 0,
  /** Signed, so probably negative while the cable goes back in; VT Fit calls it rotation speed. */
  val speed: Int = 0
)

/**
 * The VT Fit P1 MAX / P1 Plus BLE protocol, as documented in `docs/PROTOCOL.md` at the repository
 * root. Frames are `F5 LEN 00 <payload> CRC_LO CRC_HI FA`,
 * with every inner byte whose high nibble is F escaped as `F0, b & 0x0F`.
 */
object Protocol {
  val SERVICE: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
  val NOTIFY: UUID = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")
  val WRITE: UUID = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb")

  /** The trainers also advertise as fitness machines, and some only advertise that. */
  val FTMS_SERVICE: UUID = UUID.fromString("00001826-0000-1000-8000-00805f9b34fb")
  val CLIENT_CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

  private const val HEAD = 0xF5
  private const val TAIL = 0xFA
  private const val ESCAPE = 0xF0
  private const val CRC_POLY = 0xA327

  fun crc16(data: IntArray): Int {
    var crc = 0xFFFF
    for (b in data) {
      crc = crc xor b
      repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor CRC_POLY else crc ushr 1 }
    }
    return crc
  }

  /**
   * Frames a payload. The CRC covers the unescaped frame, but once escaping lengthens it, LEN is
   * set to the escaped length, as VT Fit's `encryptCmd` does and the trainer does in its replies.
   * The trainer drops a lengthened frame whose LEN is the unescaped one.
   */
  fun encode(vararg payload: Int, escape: Boolean = true): ByteArray {
    val raw = intArrayOf(HEAD, payload.size + 6, 0, *payload)
    val crc = crc16(raw)
    val framed = raw + intArrayOf(crc and 0xFF, crc ushr 8, TAIL)
    val out = ByteArrayOutputStream()
    out.write(framed.first())
    for (b in framed.sliceArray(1 until framed.size - 1)) {
      if (escape && b ushr 4 == 0xF) {
        out.write(ESCAPE)
        out.write(b and 0x0F)
      } else {
        out.write(b)
      }
    }
    out.write(framed.last())
    return out.toByteArray().also { it[1] = it.size.toByte() }
  }

  /** Undoes the escaping. Works on unsigned values so callers can index bytes directly. */
  fun unescape(frame: ByteArray): IntArray {
    val bytes = frame.map { it.toInt() and 0xFF }
    val out = ArrayList<Int>(bytes.size)
    out.add(bytes.first())
    var i = 1
    while (i < bytes.size - 1) {
      val a = bytes[i]
      val b = bytes[i + 1]
      if (a == ESCAPE && b < 0xF0) {
        out.add(ESCAPE or b)
        i += 2
      } else {
        out.add(a)
        i += 1
      }
    }
    out.add(bytes.last())
    return out.toIntArray()
  }

  /**
   * Checks an unescaped frame. When escaping lengthens a frame, the trainer puts the escaped length
   * in LEN but computes the CRC with the unescaped one, so both are accepted.
   */
  fun checkCrc(frame: IntArray): Boolean {
    if (frame.size <= 4 || frame.first() != HEAD || frame.last() != TAIL) return false
    val want = frame[frame.size - 3] or (frame[frame.size - 2] shl 8)
    val body = frame.copyOfRange(0, frame.size - 3)
    if (crc16(body) == want) return true
    body[1] = frame.size
    return crc16(body) == want
  }

  fun deviceInfo() = encode(0x01)

  fun status() = encode(0x09, 0x02)

  fun poll() = encode(0x09, 0x04)

  fun resistance(on: Boolean) = encode(0x05, if (on) 0x04 else 0x02)

  /**
   * Sets the mode and its load in the trainer's unit, in 0.1 steps. A load outside the range the
   * trainer reported is refused rather than sent: callers clamp first, so this is the last guard.
   */
  fun mode(mode: Mode, load: Double, range: WeightRange): ByteArray {
    require(range.valid) { "Invalid weight range: $range" }
    require(load in range) { "Load $load is outside ${range.min}–${range.max}" }
    val tenths = (load * 10).roundToInt()
    return encode(0x05, mode.code, tenths ushr 8, tenths and 0xFF)
  }

  /** Reads a reply, or null for acknowledgements, bad frames and anything the app ignores. */
  fun parse(frame: IntArray, layout: LiveLayout?): Reply? {
    if (!checkCrc(frame) || frame.size < 6) return null
    fun u16(i: Int) = (frame[i] shl 8) or frame[i + 1]

    return when {
      frame[3] == 0x01 && frame.size >= 18 -> Reply.DeviceInfo(
        type = u16(4),
        range = WeightRange(min = u16(13) / 10.0, max = u16(11) / 10.0),
        protocolVersion = frame[16].toByte().toInt(),
        modeSwitching = (frame[10] and 0x80) == 0
      )
      frame[3] == 0x09 && frame[4] == 0x02 ->
        Reply.Status(pounds = if (frame.size > 14) frame[11] != 0 else null)
      frame[3] == 0x09 && frame[4] == 0x04 -> parseLive(frame, layout, ::u16)
      else -> null
    }
  }

  private fun parseLive(frame: IntArray, known: LiveLayout?, u16: (Int) -> Int): Reply.Live? {
    // The handles' readings sit near the end, which shorter frames leave out: those read as 0.
    val end = frame.size - 3
    fun byte(i: Int) = if (i < end) frame[i] else 0
    fun unsigned(i: Int) = if (i + 1 < end) u16(i) else 0
    // Negative readings are in ones' complement: the bits flipped. VT Fit reads them so, and a
    // cable at rest reports a speed of FFFF, which is -0.
    fun signed(i: Int) = unsigned(i).let { if (it > 0x7FFF) -(it xor 0xFFFF) else it }

    // Without device info, guess from the length: V6 frames are at least 40 bytes.
    val layout = known ?: if (frame.size >= 40) LiveLayout.V6 else LiveLayout.OLD
    val minimum = when (layout) {
      LiveLayout.OLD -> 20
      LiveLayout.V6 -> 40
      LiveLayout.SOFT_POWER -> 23
    }
    if (frame.size < minimum) return null

    val running = frame[5] == 4
    return when (layout) {
      LiveLayout.OLD -> Reply.Live(
        running,
        Mode.fromCode(frame[8]),
        u16(9).coerceAtMost(800) / 10.0,
        frame[7],
        left = Handle(unsigned(11), byte(15), unsigned(17), signed(21), signed(33)),
        right = Handle(unsigned(13), byte(16), unsigned(19), signed(23), signed(35))
      )
      LiveLayout.V6 -> Reply.Live(
        running,
        Mode.fromCode(frame[7]),
        u16(11) / 10.0,
        frame[10],
        left = Handle(unsigned(19), byte(23), unsigned(25), signed(29), signed(33)),
        right = Handle(unsigned(21), byte(24), unsigned(27), signed(31), signed(35))
      )
      // One cable only: its readings stand for both handles.
      LiveLayout.SOFT_POWER -> Handle(unsigned(13), byte(15), unsigned(16), unsigned(18), signed(20)).let { handle ->
        Reply.Live(running, Mode.fromCode(frame[6]), u16(9) / 10.0, frame[8], left = handle, right = handle)
      }
    }
  }
}

/**
 * Reassembles frames from notifications. One notification can carry several frames, and a frame
 * longer than the MTU arrives split. F5 and FA never appear escaped inside a frame, so they mark
 * the boundaries.
 */
class FrameReader {
  private val buffer = ByteArrayOutputStream()
  private var inFrame = false

  fun feed(chunk: ByteArray): List<ByteArray> {
    val frames = mutableListOf<ByteArray>()
    for (byte in chunk) {
      val b = byte.toInt() and 0xFF
      if (b == 0xF5) {
        buffer.reset()
        inFrame = true
      }
      if (!inFrame) continue
      buffer.write(b)
      if (b == 0xFA) {
        frames.add(buffer.toByteArray())
        buffer.reset()
        inFrame = false
      } else if (buffer.size() > 256) {
        buffer.reset()
        inFrame = false
      }
    }
    return frames
  }
}
