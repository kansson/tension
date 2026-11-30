package expo.modules.trainer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
  /** The range the tested P1 Max reports. */
  private val p1Max = WeightRange(min = 2.0, max = 75.0)

  private val p1MaxInfo = "F51F0001001F00AC5DC30002EE00140A06" + "00".repeat(11) + "CCD0FA"

  private fun hex(text: String) = text.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

  private fun frame(text: String) = Protocol.unescape(hex(text))

  @Test
  fun encodesTheDocumentedCommands() {
    assertArrayEquals(hex("F5 08 00 05 04 99 C2 FA"), Protocol.resistance(true))
    assertArrayEquals(hex("F5 08 00 05 02 EE E2 FA"), Protocol.resistance(false))
    assertArrayEquals(hex("F5 0A 00 05 06 00 C8 E6 66 FA"), Protocol.mode(Mode.STANDARD, 20.0, p1Max))
    assertArrayEquals(hex("F5 07 00 01 26 D8 FA"), Protocol.deviceInfo())
    assertArrayEquals(hex("F5 08 00 09 04 16 77 FA"), Protocol.poll())
  }

  @Test
  fun encodesLoadsInTenths() {
    assertArrayEquals(intArrayOf(0x05, 0x0A, 0x00, 0xFF), Protocol.unescape(Protocol.mode(Mode.CHAIN, 25.5, p1Max)).copyOfRange(3, 7))
    assertArrayEquals(intArrayOf(0x05, 0x08, 0x02, 0xEE), Protocol.unescape(Protocol.mode(Mode.ECCENTRIC, 75.0, p1Max)).copyOfRange(3, 7))
    assertArrayEquals(intArrayOf(0x05, 0x0D, 0x00, 0x14), Protocol.unescape(Protocol.mode(Mode.SPEED, 2.0, p1Max)).copyOfRange(3, 7))
    // Half units, as a total of 17 sets on each cable.
    assertArrayEquals(intArrayOf(0x05, 0x06, 0x00, 85), Protocol.unescape(Protocol.mode(Mode.STANDARD, 8.5, p1Max)).copyOfRange(3, 7))
    // 0.1 steps survive floating point: 12.3 * 10 is 122.99999999999999.
    assertArrayEquals(intArrayOf(0x05, 0x06, 0x00, 123), Protocol.unescape(Protocol.mode(Mode.STANDARD, 12.3, p1Max)).copyOfRange(3, 7))
  }

  @Test
  fun givesLengthenedFramesTheirEscapedLength() {
    // 15 and 19 kg were ignored by the trainer while LEN said 0A.
    assertArrayEquals(hex("F5 0B 00 05 06 00 96 F0 09 35 FA"), Protocol.mode(Mode.STANDARD, 15.0, p1Max))
    assertArrayEquals(hex("F5 0B 00 05 06 00 BE D2 F0 01 FA"), Protocol.mode(Mode.STANDARD, 19.0, p1Max))
    assertArrayEquals(hex("F5 0D 00 05 06 00 F0 0A F0 09 F0 0E FA"), Protocol.mode(Mode.STANDARD, 25.0, p1Max))
    // Frames that need no escaping keep their length.
    assertArrayEquals(hex("F5 0A 00 05 06 00 C8 E6 66 FA"), Protocol.mode(Mode.STANDARD, 20.0, p1Max))
  }

  @Test
  fun refusesLoadsOutsideTheTrainersRange() {
    for (load in listOf(75.1, 1.9, 0.0, -5.0, 6553.5, Double.NaN, Double.POSITIVE_INFINITY)) {
      assertThrows(load.toString(), IllegalArgumentException::class.java) { Protocol.mode(Mode.STANDARD, load, p1Max) }
    }
    for (range in listOf(WeightRange(0.0, 75.0), WeightRange(75.0, 2.0), WeightRange(20.0, 20.0))) {
      assertThrows(range.toString(), IllegalArgumentException::class.java) { Protocol.mode(Mode.STANDARD, 20.0, range) }
    }
  }

  @Test
  fun escapingRoundTrips() {
    for (payload in listOf(intArrayOf(0x05, 0x06, 0x00, 0xFF), intArrayOf(0xF0, 0xF5, 0xFA), (240..255).toList().toIntArray())) {
      val raw = Protocol.encode(*payload, escape = false)
      val escaped = Protocol.encode(*payload)
      assertTrue(escaped.drop(1).dropLast(1).all { (it.toInt() and 0xF0) != 0xF0 || it.toInt() and 0xFF == 0xF0 })
      // Only LEN differs once unescaped: it gives the escaped length, as the trainer expects.
      val unescaped = Protocol.unescape(escaped)
      assertEquals(escaped.size, unescaped[1])
      assertArrayEquals(raw.map { it.toInt() and 0xFF }.toIntArray().also { it[1] = escaped.size }, unescaped)
      assertTrue(Protocol.checkCrc(unescaped))
    }
  }

  @Test
  fun acceptsRealDeviceFrames() {
    for (text in listOf(
      p1MaxInfo,
      "F50F00090200000001000100D47CFA",
      "F509000C0B0A8710FA",
      "F5280009040202060600000032003200310031000000000000000300030000000000000000309FFA",
      // Escaped on the wire: LEN says 0x2C, but the CRC was computed with 0x28.
      "F52C000904020206060000003C003C00310031000000000000000300030000FFF80000FFFF5BADFA"
    )) {
      assertTrue(text, Protocol.checkCrc(frame(text)))
    }
  }

  @Test
  fun readsDeviceInfo() {
    val info = Protocol.parse(frame(p1MaxInfo), null)
    assertEquals(Reply.DeviceInfo(type = 31, range = p1Max, protocolVersion = 6, modeSwitching = true), info)
    assertEquals(LiveLayout.V6, (info as Reply.DeviceInfo).layout)
    assertTrue(info.supported)
  }

  /** Device info with the P1 Max's fields, changed one at a time. */
  private fun deviceInfo(type: Int = 31, features: Int = 0, max: Int = 750, min: Int = 20) =
    Protocol.parse(
      Protocol.unescape(
        Protocol.encode(0x01, type ushr 8, type and 0xFF, 0x00, 0xAC, 0x5D, 0xC3, features, max ushr 8, max and 0xFF, min ushr 8, min and 0xFF, 0x0A, 0x06, *IntArray(11))
      ),
      null
    ) as Reply.DeviceInfo

  @Test
  fun supportsOnlyKnownTrainersWithASaneRange() {
    assertTrue(deviceInfo().supported)
    assertFalse("unknown type", deviceInfo(type = 35).supported)
    assertFalse("no minimum", deviceInfo(min = 0).supported)
    assertFalse("minimum above maximum", deviceInfo(min = 800).supported)
    assertFalse("mode switching off", deviceInfo(features = 0x80).modeSwitching)
    assertTrue("bit 6 is not bit 7", deviceInfo(features = 0x40).modeSwitching)
  }

  @Test
  fun readsStatus() {
    assertEquals(Reply.Status(pounds = false), Protocol.parse(frame("F50F00090200000001000100D47CFA"), LiveLayout.V6))
  }

  @Test
  fun readsV6LiveData() {
    val stopped = frame("F5280009040202060600000032003200310031000000000000000300030000000000000000309FFA")
    val atRest = Handle(rope = 3)
    assertEquals(
      Reply.Live(running = false, mode = Mode.STANDARD, load = 5.0, fault = 0, left = atRest, right = atRest),
      Protocol.parse(stopped, LiveLayout.V6)
    )

    val running = Protocol.unescape(Protocol.encode(0x09, 0x04, 4, 4, 0x0A, 0x0A, 0, 4, 0x00, 0xC8, *IntArray(26)))
    assertEquals(Reply.Live(running = true, mode = Mode.CHAIN, load = 20.0, fault = 4), Protocol.parse(running, LiveLayout.V6))
  }

  @Test
  fun readsEachHandleFromV6LiveData() {
    // Captured at rest: right power F8 FF and speed FF FF, in ones' complement -7 and -0.
    val rest = Protocol.parse(
      frame("F52C000904020206060000003C003C00310031000000000000000300030000FFF80000FFFF5BADFA"),
      LiveLayout.V6
    ) as Reply.Live
    assertEquals(Handle(rope = 3), rest.left)
    assertEquals(Handle(rope = 3, power = -7, speed = 0), rest.right)

    // Mid-rep: 18 and 17 reps, 22 and 21 a minute, 0x0460 and 0x0151 out, 0x00C8 W and 0xFF37 W.
    val pulling = Protocol.unescape(
      Protocol.encode(
        0x09, 0x04, 4, 4, 6, 6, 0, 0, 0x00, 0x50, 0x00, 0x50, 0x00, 0x31, 0x00, 0x31,
        0x00, 18, 0x00, 17, 22, 21, 0x04, 0x60, 0x01, 0x51, 0x00, 0xC8, 0xFF, 0x37, 0x01, 0x2C, 0xFE, 0xD3
      )
    )
    val live = Protocol.parse(pulling, LiveLayout.V6) as Reply.Live
    assertEquals(Handle(reps = 18, frequency = 22, rope = 1120, power = 200, speed = 300), live.left)
    assertEquals(Handle(reps = 17, frequency = 21, rope = 337, power = -200, speed = -300), live.right)
  }

  @Test
  fun readsOneHandleForBothFromSoftPowerLiveData() {
    val frame = Protocol.unescape(
      Protocol.encode(0x09, 0x04, 4, 6, 0, 0, 0x00, 0x64, 0, 0, 0x00, 5, 30, 0x01, 0x90, 0x00, 0x50, 0xFF, 0xF5)
    )
    val live = Protocol.parse(frame, LiveLayout.SOFT_POWER) as Reply.Live
    val handle = Handle(reps = 5, frequency = 30, rope = 400, power = 80, speed = -10)
    assertEquals(handle, live.left)
    assertEquals(handle, live.right)
  }

  @Test
  fun readsOldLiveData() {
    val old = Protocol.unescape(Protocol.encode(0x09, 0x04, 4, 0, 0, 6, 0x00, 0xC8, 0, 3, 0, 4, 0, 0, 1, 0, 2, 0))
    assertEquals(
      Reply.Live(
        running = true,
        mode = Mode.STANDARD,
        load = 20.0,
        fault = 0,
        left = Handle(reps = 3, rope = 256),
        right = Handle(reps = 4, rope = 512)
      ),
      Protocol.parse(old, LiveLayout.OLD)
    )
  }

  @Test
  fun ignoresAcknowledgementsAndBadFrames() {
    assertEquals(null, Protocol.parse(frame("F50A00D00502008F69FAF509000C09029338FA".substring(0, 20)), LiveLayout.V6))
    assertEquals(null, Protocol.parse(frame("F50F00090200000001000100D47DFA"), LiveLayout.V6))
  }

  @Test
  fun reassemblesSplitAndJoinedNotifications() {
    val reader = FrameReader()
    val joined = hex("F50A00D00502008F69FAF509000C09029338FA")
    assertEquals(2, reader.feed(joined).size)

    val live = hex("F5280009040202060600000032003200310031000000000000000300030000000000000000309FFA")
    assertEquals(0, reader.feed(live.copyOfRange(0, 20)).size)
    val rest = reader.feed(live.copyOfRange(20, live.size))
    assertEquals(1, rest.size)
    assertArrayEquals(live, rest.single())
  }
}
