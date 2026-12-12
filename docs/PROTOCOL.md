# VT Fit P1 MAX BLE protocol

Reverse engineered from VT Fit 1.3.3 (`com.renhesports.rh_fitness_flutter`, Flutter/Dart 3.7.2) by
decompiling `libapp.so` with blutter, then tested on a P1 Max (2026-10-01). The P1 Max reports
device type 31, brand 172, device code 24003, protocol version 6, weight range 2.0–75.0.

Confirmed on the device: framing, CRC, escaping, startup sequence, device info, status, volume,
resistance on/off, and the Standard, Eccentric, Chain and Speed modes. These findings came from a
Python test client that has since been removed; the app's implementation is
`modules/trainer/android/src/main/java/expo/modules/trainer/Protocol.kt`, and its tests
(`ProtocolTest.kt`) keep the frames captured from the device.

## Connection

|                       | UUID                                            |
| --------------------- | ----------------------------------------------- |
| Service               | `FFF0` (`0000fff0-0000-1000-8000-00805f9b34fb`) |
| Notify (device → app) | `FFF1`                                          |
| Write (app → device)  | `FFF2`, write without response                  |

The device advertises as `P1 Max`. The app scans for service `FFF0` or FTMS `1826` and connects
to the first result that also advertises `FFF0` or is named `P1…`, since gyms are full of other FTMS
machines; a saved trainer is scanned for by its address instead. Manufacturer data:
`[0..1]` company ID (`0xCB90` or `0x912F`), `[2..3]` device type, `[4..5]` device code, `[6..7]` brand.

No pairing or authentication is involved.

## Framing

```
F5 LEN 00 <payload> CRC_LO CRC_HI FA
```

- `LEN` is the total frame length as sent, after escaping: `len(payload) + 6` when nothing is
  escaped. The CRC is still computed with the unescaped length, `len(payload) + 6`.
- CRC-16 over `F5 … end of payload`: start value `0xFFFF`; for each byte `crc ^= b`; then repeat 8 times:
  `crc = (crc >> 1) ^ 0xA327` if the low bit is set, otherwise `crc >>= 1`. Stored little-endian.
- Escaping: every byte between the first and last whose high nibble is `F` (`F0`–`FF`) is sent as `F0`,
  then `b & 0x0F`. Receivers reverse this before checking the CRC.
- Both sides set `LEN` this way. VT Fit's `encryptCmd` computes the CRC, escapes the frame, then
  writes the escaped length into `LEN`; the trainer does the same in its replies. The trainer
  ignores a lengthened frame whose `LEN` is the unescaped length: before this was known, the app
  could not set 15 or 19 kg (`F5 0B 00 05 06 00 96 F0 09 35 FA` is 15 kg). VT Fit's receiver drops
  the trainer's lengthened frames; `Protocol.checkCrc` accepts either length.
- One notification can carry several frames back to back; split them on `F5 … FA`.

Examples:

| Command              | Frame                                                        |
| -------------------- | ------------------------------------------------------------ |
| Resistance on        | `F5 08 00 05 04 99 C2 FA`                                    |
| Resistance off       | `F5 08 00 05 02 EE E2 FA`                                    |
| Standard mode, 20 kg | `F5 0A 00 05 06 00 C8 E6 66 FA`                              |
| Standard mode, 15 kg | `F5 0B 00 05 06 00 96 F0 09 35 FA` (escaped, so `LEN` is 0B) |
| Device info          | `F5 07 00 01 26 D8 FA`                                       |
| Live data poll       | `F5 08 00 09 04 16 77 FA`                                    |

## Session

1. Enable notifications on `FFF1`.
2. Send `01` every 200 ms until a `01` reply arrives.
3. Send `09 02` three times, 150 ms apart.
4. Every 300 ms, send the next queued command if there is one; otherwise send the `09 04` poll.
   VT Fit's own app also sends `09 02` after every 50th received frame; this app reads the status
   only at the start, so a unit changed on the trainer mid-connection shows after reconnecting.

## Commands (payloads)

| Payload            | Meaning                                                                                                         |
| ------------------ | --------------------------------------------------------------------------------------------------------------- |
| `01`               | Request device info                                                                                             |
| `09 02`            | Request status/settings                                                                                         |
| `09 04`            | Poll live data                                                                                                  |
| `05 04`            | **Resistance on** (motor engaged)                                                                               |
| `05 02`            | **Resistance off**                                                                                              |
| `05 06 HH LL`      | **Standard** mode, load = `HHLL / 10` in the trainer's unit (kg on the tested P1 Max)                           |
| `05 08 HH LL`      | **Eccentric** mode, load ×10                                                                                    |
| `05 0A HH LL`      | **Chain** mode (load rises with distance pulled), load ×10                                                      |
| `05 0D HH LL`      | **Speed** mode (load rises with speed), load ×10                                                                |
| `03 01 V H C U`    | Settings: voice broadcast `V` (0/1), handle mode `H`, change-while-running `C` (0/1), unit `U` (0 = kg, 1 = lb) |
| `0C 0B`            | Get voice volume                                                                                                |
| `0C 0D VV`         | Set voice volume                                                                                                |
| `0C 00`            | Reboot the Bluetooth module                                                                                     |
| `0C 03 <12 bytes>` | Set BLE name (sent unescaped)                                                                                   |
| `0C 06 <12 bytes>` | Set music name (sent unescaped)                                                                                 |

The trainer's own buttons change the load 1 kg at a time (seen on the P1 Max), so the app steps by
whole units too, although the frame carries tenths. Half units are taken: the P1 Max reported 7.5 in
live data 0.4 s after `05 06 00 4B` and kept it (2026-12-05), so a total of 15 is 7.5 on each cable.
Whether it pulls finer than whole units has not been measured.

The load is most likely per cable: the P1 Max's device-info range is 2–75 and it is sold as 150 kg in
total, 75 kg per side. The app takes the load as one cable's and can show it doubled as the total.

Despite its name, VT Fit's `translateToKG` converts the weight from the unit the app shows to the
trainer's unit (status `d[11]`): ×2.20462 for a kg app and a lb trainer, ÷2.20462 the other way, and
unchanged when they match. So the load is always sent in the trainer's unit. Its defaults are 6 kg
(Standard), 10 kg (Eccentric), 15 kg (Chain) and 20 (Speed). The app won't change mode while resistance is on
("Please stop the device first"), so the safe order is `05 02`, then the new mode, then `05 04`. A new
load in the current mode is sent straight away while running.

## Replies

`d[i]` is a byte of the unescaped frame, so `d[3]` is the command. Multi-byte values are big-endian.

### `01` device info (length ≥ 18)

| Bytes       | Field                                                                                       |
| ----------- | ------------------------------------------------------------------------------------------- |
| `d[4..5]`   | Device type: 30 old, 31 powerBoard (P1 Plus), 32 trainBench, 33 softPower, 35 powerAdvanced |
| `d[6..7]`   | Brand code                                                                                  |
| `d[8..9]`   | Device code                                                                                 |
| `d[10]`     | Feature bits. Bit 7 means mode switching isn't supported; bit 6 is unknown                  |
| `d[11..12]` | Max weight ×10 (75.0 on the P1 Max, set to kg)                                              |
| `d[13..14]` | Min weight ×10 (2.0 on the P1 Max, set to kg)                                               |
| `d[15]`     | Unknown                                                                                     |
| `d[16]`     | Protocol version (signed). Above 5 selects the V6 live-data layout                          |

### `09 02` status

| Bytes   | Field                                         |
| ------- | --------------------------------------------- |
| `d[5]`  | Probably the run state (2 stopped, 4 running) |
| `d[8]`  | Voice broadcast, 1 = on (length > 12)         |
| `d[9]`  | Handle mode (length > 12)                     |
| `d[10]` | Change-while-running, 1 = yes (length > 12)   |
| `d[11]` | Unit, 0 = kg, otherwise lb (length > 14)      |

The P1 Max sends `F5 0F 00 09 02 00 00 00 01 00 01 00 D4 7C FA`: voice on, handle mode 0,
change-while-running on, kg.

### `09 04` live data

The layout depends on the device type and protocol version: types 30–32 use the old layout when the
version is 5 or lower and V6 above that; type 33 has its own layout. VT Fit ignores data from any other type;
this app guesses from the length instead (40 bytes or more is V6), as it does before the `01` reply
arrives. VT Fit assumes version 4 (the old layout) until then. It also drops back to version 4 when a
`09 02` status reply has `d[5]` 2 or 4. The one status frame captured from the P1 Max had `d[5]` 0, so
it's unclear whether this rule ever applies to it; the app ignores it and keeps the layout from device info.

| Field                | Old (≥ 20 bytes)                        | V6 (≥ 40 bytes)                    | Type 33 (≥ 23 bytes) |
| -------------------- | --------------------------------------- | ---------------------------------- | -------------------- |
| Run state (4 = on)   | `d[5]`                                  | `d[5]`                             | `d[5]`               |
| Mode (6/8/10/13)     | `d[8]`                                  | `d[7]`                             | `d[6]`               |
| Error                | `d[7]`                                  | `d[10]`                            | `d[8]`               |
| Load ×10             | `d[9..10]` (capped at 800)              | `d[11..12]`                        | `d[9..10]`           |
| Reps L / R           | `d[11..12]` / `d[13..14]`               | `d[19..20]` / `d[21..22]`          | `d[13..14]`          |
| Frequency L / R      | `d[15]` / `d[16]`                       | `d[23]` / `d[24]`                  | `d[15]`              |
| Rope length L / R    | `d[17..18]` / `d[19..20]`               | `d[25..26]` / `d[27..28]`          | `d[16..17]`          |
| Power W L / R        | `d[21..22]` / `d[23..24]` (length > 33) | `d[29..30]` / `d[31..32]` (signed) | `d[18..19]`          |
| Speed L / R (signed) | `d[33..34]` / `d[35..36]` (length > 36) | `d[33..34]` / `d[35..36]`          | `d[20..21]`          |

Type 33 reports one side only; its single reps, frequency, rope length, power and speed values stand
for both. The app reads the per-handle fields that fit inside the frame and treats missing ones as 0.

VT Fit names the per-handle fields `leftCount`/`rightCount`, `leftFrequency`/`rightFrequency` and
`leftLength`/`rightLength`. How it uses them:

- **Reps** are the trainer's own running count for each handle. No command resets them. VT Fit counts
  only while the run state is 4. While released it just follows the raw counts as a baseline. A
  live data reply where either count changed adds one rep, at most once every 900 ms, so both handles
  pulled together count once.
  On the P1 Max the count goes up each time a cable winds back in, small moves included: squats
  started standing counted at the bottom, and shifting the feet counted (2026-12-12). This app
  counts reps from the rope length instead (see below).
- **Rope length** is divided by 10 for its chart, whose axis runs to 260 by default. The raw value is
  most likely mm. The P1 Max reports 3 at rest.
- **Power** is shown unscaled as watts, and **speed** unscaled as "rotation speed" (转速). Both are
  only shown on a debug overlay.
- **Frequency** is only stored in the uploaded workout record, never shown.
- Negative power and speed are in **ones' complement**: VT Fit flips the bits of anything above
  `7FFF` and negates the result. A cable at rest reports a speed of `FF FF`, which is −0. The app
  reads them the same way.

The load is in the device's unit (kg or lb, from status `d[11]`). Error codes: 1–3 restart the device;
4 overheating; 5–6 check the rope; 7–9 restart or contact support.

### Others

- `0C 0B`: volume reply, `d[5]` = volume.
- ACKs: `0C 03` BLE name, `0C 06` music name, `0C 0D` volume.
- `D0 05 XX 00`: ACK for every `05` command; `XX` echoes the sub-command (`02`, `04`, `06`, …).
  The trainer sends each ACK twice, each followed by `0C 09 NN`. `NN` differs per command (`02` off,
  `03` on, `31` Standard) and might be a voice prompt ID; the app ignores it.
- `0E 04`: sent once after connecting; meaning unknown, and the app ignores it.

### Example: P1 Max, Standard 6, resistance on

```
F5 28 00 09 04 04 04 06 06 00 00 00 3C 00 3C 00 31 00 31 00 00 …
               │  │  │  │        └─ load ×10 (60 = 6.0), repeated in d[13..14]
               │  │  │  └─ d[8] mode again
               │  │  └─ d[7] mode 6 = Standard
               │  └─ d[6] state again
               └─ d[5] state 4 = on
```

## Safeguards in this app

The trainer pulls against a person, so the app only sends what VT Fit would, within what the trainer
says it can do:

- Nothing but `01` is sent until device info arrives. A trainer that never answers is let go as a
  lost connection. One with an unknown device type (VT Fit reads live data from types 30–33 only) or
  a range that isn't `0 < min < max` is let go as unsupported.
- Every load is rounded to half a unit and clamped to the reported range. − and + move each cable
  one unit (the step of the trainer's own buttons), or the total one unit, half on each cable, while
  weights show in total. `Protocol.mode` also refuses a load outside the range, or one that isn't a
  number, instead of sending it.
- Mode changes go out as `05 02`, the mode, then `05 04` only if the app had the trainer running.
  The release is sent whenever the app or the trainer's last live data says it is running. Mode
  changes aren't sent to a trainer whose feature bit 7 is set.
- A load carries a mode, so one is not sent while the trainer runs in a mode other than the app's
  with nothing else waiting (a mode change it missed); the app takes the trainer's mode back
  instead. A load sent again because live data has not reported it goes out in the mode the
  trainer reports.
- Stop goes out before anything else waiting and cancels any waiting `05 04`.
- Start isn't sent while live data reports an error, even if the error arrived after Start was
  pressed.
- A write the link refuses is sent again before anything else. Disconnecting tries the release up
  to three times before closing.
- A connection that stops working ends as lost instead of staying connected: ten refused writes in a
  row, five seconds without any reply to the polls, or an unexpected error in the session. A
  release is tried first. A connection still setting up after 20 seconds ends as lost too. Intents from JS run on the main thread, with the session.
- The app never sends settings (`03 01`), names, volume or reboot commands.

## Reps in this app

`RepCounter` (`Workout.kt`) counts reps from each handle's rope length, not the trainer's count:

- Reps only count while the trainer reports the resistance on, as in VT Fit.
- A set starts whenever the resistance goes on, from the app or the trainer's own button, and
  ends when it is released. New set ends the set under way and starts the next.
- A finished set with reps goes into the history for the connection, which the next connection
  clears. Nothing is saved between connections.
- Each handle's reps start and end at its home: where the cable is first held still for 0.6 s in
  the set, off the base (rope over 5 cm), or, if it never stops, where it first turns back 5 cm
  after a move of 15 cm. The first move of 15 cm or more from home sets which way the reps go: out
  (curls, rows, presses) or in (squats started standing).
- A rep counts when the cable comes back within 25% of its move from home, after going at least
  15 cm and at least 40% of the handle's last rep. Smaller moves are adjusting, and never count.
- Home follows the handle between reps: further home than before, or held still for 0.6 s. Before
  the set's first rep, holding still for 1.5 s anywhere makes that home, as the handle was being
  brought into position. Reps that come back 15 cm or more but short of home, then head out again,
  move home to where they turned. Putting a handle down on the base drops the rep under way.
- Known limits: picked up and straight into curls without stopping, the reps count at the top; a
  first rep held for 1.5 s at its turn starts the reps from there. Both still count every rep but
  the last.
- A rep on one handle within 900 ms of a rep on the other counts as the same rep.
- With the rep sound on (a setting kept by the app), each counted rep plays a short chime from the
  foreground service and then the phone's text to speech says the set's count, also with another
  app in front or the phone locked. With it off, reps count silently.
- The meters scale each rope length to the longest pull seen since connecting, with a floor of 200
  raw units (likely 20 cm). Each meter marks where that handle's last rep turned: the top of a
  curl, the bottom of a squat.

Debug builds can connect to `SimulatedLink` instead of Bluetooth (Settings → Developer → Simulated
trainer). It answers with the captured device info and status, and its live data comes from a
scripted lifter doing reps.

## Unknowns

- In V6 frames, `d[13..14]` repeats the load and `d[15..18]` changes when the rope moves
  (`00 31 00 31` at rest, `00 3C 00 3C` after release); they may be a right-side load or target values.
- The units of rope length (likely mm), speed and frequency. None of these has been captured
  from the device during a lift yet. `adb logcat -s Trainer` logs each change in live data,
  including both handles.
- When the trainer's rep counts reset, if ever (at power-on, or when the resistance goes on).
- Whether device info reports the range in kg or in the trainer's unit when it is set to lb. The app
  treats it as the trainer's unit; if it is in kg, that only lowers the most the app will set.
- What the trainer does with the resistance when the Bluetooth connection drops without a release.
- How long the trainer takes to report a new load in live data. Stepping in the app went back to the
  old weight when it was read 700 ms after sending, so the app now keeps the weight it set until live
  data reports it, for 1.5 s after each send, and sends the load again up to 3 times in all (in the
  mode the trainer reports, never a mode change). `adb logcat -s Trainer` shows each command sent and
  each change in live data.
- `d[15]` of device info, and a u16 the app stores but never reads (old `d[29..30]`, V6 `d[15..16]`).
