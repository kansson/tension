package expo.modules.trainer

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

enum class Connection(val id: String) {
  IDLE("idle"),
  SEARCHING("searching"),
  CONNECTING("connecting"),
  CONNECTED("connected")
}

/** Why the last connection attempt ended, shown until the next one starts. */
enum class Problem(val id: String) {
  PERMISSION("permission"),
  BLUETOOTH_OFF("bluetoothOff"),
  NOT_FOUND("notFound"),
  LOST("lost"),
  /** The trainer identified itself as a model, or with a weight range, the app cannot control. */
  UNSUPPORTED("unsupported")
}

/**
 * Whether weights are shown and typed for one cable or for both together. The trainer always takes
 * one cable's weight, and both cables always pull the same, so the total is twice it.
 */
enum class WeightView(val id: String, val cables: Int) {
  CABLE("cable", 1),
  TOTAL("total", 2);

  val other: WeightView
    get() = if (this == CABLE) TOTAL else CABLE

  companion object {
    fun fromId(id: String?) = entries.firstOrNull { it.id == id }
  }
}

/**
 * How loud the rep sound plays: the chime's and the spoken count's share of the phone's media
 * volume, and how far [Loudness] lifts both above it, in millibels. [LOUD] goes past what the media
 * volume alone allows.
 */
enum class RepSoundLevel(val id: String, val chime: Float, val speech: Float, val boost: Int) {
  QUIET("quiet", 0.25f, 0.4f, 0),
  NORMAL("normal", 0.6f, 1f, 0),
  LOUD("loud", 1f, 1f, 1000);

  companion object {
    fun fromId(id: String?) = entries.firstOrNull { it.id == id }
  }
}

/** Everything the app and the overlay show. Weights are one cable's, in the trainer's unit. */
data class TrainerState(
  val connection: Connection = Connection.IDLE,
  val problem: Problem? = null,
  val deviceName: String? = null,
  /** The Bluetooth address of the trainer being connected to, or last connected. */
  val address: String? = null,
  val running: Boolean = false,
  val mode: Mode = Mode.STANDARD,
  val weight: Double = Mode.STANDARD.defaultWeight,
  val minWeight: Double = 2.0,
  val maxWeight: Double = 75.0,
  val pounds: Boolean = false,
  /** The trainer's error code: 1–3 and 7–9 need a restart, 4 is overheating, 5–6 the rope. */
  val fault: Int = 0,
  val overlay: Boolean = false,
  val weightView: WeightView = WeightView.CABLE,
  /** A chime for each rep, which plays even while another app is in front. */
  val repSound: Boolean = true,
  val repSoundLevel: RepSoundLevel = RepSoundLevel.NORMAL,
  /** Debug builds only: connect to [SimulatedLink] instead of a trainer over Bluetooth. */
  val simulated: Boolean = false
) {
  val connected: Boolean
    get() = connection == Connection.CONNECTED

  fun toMap(): Map<String, Any?> = mapOf(
    "connection" to connection.id,
    "problem" to problem?.id,
    "deviceName" to deviceName,
    "address" to address,
    "running" to running,
    "mode" to mode.id,
    "weight" to weight,
    "minWeight" to minWeight,
    "maxWeight" to maxWeight,
    "unit" to if (pounds) "lb" else "kg",
    "fault" to fault,
    "overlay" to overlay,
    "weightView" to weightView.id,
    "repSound" to repSound,
    "repSoundLevel" to repSoundLevel.id,
    "simulated" to simulated
  )
}

/**
 * The single owner of the trainer connection, shared by the app and the overlay. It runs the same
 * session as VT Fit: ask for device info until it answers, ask for status three times, then send
 * one queued command or a live data poll every 300 ms. Changes show at once and are confirmed by
 * the live data once their commands have gone out.
 *
 * Nothing is sent until the trainer has said what it is: an unsupported model is let go, and every
 * load is clamped to the range it reported. Stopping jumps the queue, and resistance is never
 * engaged while the trainer reports an error.
 */
object Trainer {
  /** The trainer's own buttons move one unit at a time, so the app's steps land on the same weights. */
  const val WEIGHT_STEP = 1.0

  /**
   * The finest weight the app sets on a cable: half a unit, so that weights shown in total move one
   * whole unit at a time. The frame carries tenths.
   */
  const val WEIGHT_RESOLUTION = 0.5

  private const val SEND_INTERVAL_MS = 300L
  private const val DEVICE_INFO_INTERVAL_MS = 200L
  private const val STATUS_INTERVAL_MS = 150L

  /** Live data sent before the trainer applied a command would undo the change on screen. */
  private const val SETTLE_MS = 700L

  /**
   * How long the trainer gets to report a weight the app sent, while the app keeps showing it. The
   * trainer can take longer than [SETTLE_MS] to report a new weight, and taking the old one back
   * would make the next step start from it.
   */
  private const val CONFIRM_MS = 1500L

  /**
   * How often a weight is sent before the app takes the trainer's word for it. The trainer can
   * miss a load that follows another closely, as quick presses of − and + send.
   */
  private const val WEIGHT_ATTEMPTS = 3

  /**
   * Quick changes of weight, such as presses of − and + in a row, settle into one: the load goes
   * out once the weight has stayed put this long. The screen follows every change at once.
   */
  private const val WEIGHT_DEBOUNCE_MS = 400L

  private const val TAG = "Trainer"

  /** Writes the link refuses in a row, about three seconds' worth, before it counts as lost. */
  private const val MAX_REFUSALS = 10

  /** How long a connected trainer may stay silent, answering no poll, before it counts as lost. */
  private const val SILENCE_MS = 5000L

  private const val PREFERENCES = "trainer"
  private const val WEIGHT_VIEW = "weightView"
  private const val REP_SOUND = "repSound"
  private const val REP_SOUND_LEVEL = "repSoundLevel"
  private const val SIMULATED = "simulated"

  /** How often a refused write is tried again while letting go, so the release is not lost. */
  private const val RELEASE_ATTEMPTS = 3
  private const val RELEASE_RETRY_MS = 100L

  /** How long after a rep's chime its count is said, so the two follow rather than overlap. */
  private const val COUNT_AFTER_CHIME_MS = 150L

  /** How long music stays lowered after the rep sound has ended, so it does not rise mid-word. */
  private const val DUCK_AFTER_MS = 500L

  /** The chime's length, for when nothing is said after it. */
  private const val CHIME_MS = 350L

  /** Music comes back up after this long even if speech never says it is done. */
  private const val DUCK_LONGEST_MS = 4000L

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val mutableState = MutableStateFlow(TrainerState())
  private val mutableWorkout = MutableStateFlow(WorkoutState())
  private val counter = RepCounter()

  /** The rep sound's session and its lift above the media volume; made once there is a context. */
  private var loudness: Loudness? = null
  private var repSound: RepSound? = null

  /** Says each rep's count after its chime; held ready while a trainer is connected with the sound on. */
  private var repCount: Speaker? = null
  private var counting: Job? = null

  /** Lowers music while the rep sound plays; made once there is a context. */
  private var ducking: Ducking? = null
  private var unducking: Job? = null
  private var appContext: Context? = null
  private val sets = SetLog()
  private val mutableHistory = MutableStateFlow<List<SetRecord>>(emptyList())

  private val queue = CommandQueue()
  private val weights = Mode.entries.associateWith { it.defaultWeight }.toMutableMap()
  private var link: Link? = null
  private var preferences: SharedPreferences? = null
  private var session: Job? = null
  private var weightChange: Job? = null
  private var layout: LiveLayout? = null
  private var info: Reply.DeviceInfo? = null
  private var debuggable = false

  /** What the trainer last reported, which can differ from what the app shows while commands settle. */
  private var trainerRunning = false
  private var settleUntil = 0L

  /** When the trainer last sent anything, to notice a connection that died without saying so. */
  private var lastFrameAt = 0L

  /** The weight the app last set, until the trainer reports it or [CONFIRM_MS] passes. */
  private var pendingWeight: Double? = null
  private var pendingUntil = 0L
  private var pendingAttempts = 0
  private var lastLive: Reply.Live? = null

  val state: StateFlow<TrainerState> = mutableState.asStateFlow()

  /** The set under way, which changes with every live data reply while the cables move. */
  val workout: StateFlow<WorkoutState> = mutableWorkout.asStateFlow()

  /** The sets finished since connecting, oldest first. */
  val history: StateFlow<List<SetRecord>> = mutableHistory.asStateFlow()

  val bluetoothPermissions: Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
      arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

  /**
   * Reads the saved preferences. The app, the service and the Quick Settings tile each call it, as
   * any of them can start the process; only the first call reads.
   */
  fun restore(context: Context) {
    if (preferences != null) return
    val saved = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    preferences = saved
    appContext = context.applicationContext
    debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val view = WeightView.fromId(saved.getString(WEIGHT_VIEW, null)) ?: WeightView.CABLE
    mutableState.update {
      it.copy(
        weightView = view,
        repSound = saved.getBoolean(REP_SOUND, true),
        repSoundLevel = RepSoundLevel.fromId(saved.getString(REP_SOUND_LEVEL, null)) ?: RepSoundLevel.NORMAL,
        simulated = debuggable && saved.getBoolean(SIMULATED, false)
      )
    }
  }

  /** A chime and the count for each rep, kept between app starts. */
  fun setRepSound(on: Boolean) {
    preferences?.edit()?.putBoolean(REP_SOUND, on)?.apply()
    mutableState.update { it.copy(repSound = on) }
    syncSpeaker()
  }

  /** How loud the rep sound plays, kept between app starts. Plays the chime at it, to be heard. */
  fun setRepSoundLevel(level: RepSoundLevel) {
    preferences?.edit()?.putString(REP_SOUND_LEVEL, level.id)?.apply()
    mutableState.update { it.copy(repSoundLevel = level) }
    duck(CHIME_MS + DUCK_AFTER_MS)
    chime(level)
  }

  /** Debug builds only. Takes effect from the next connection. */
  fun setSimulated(on: Boolean) {
    if (!debuggable) return
    preferences?.edit()?.putBoolean(SIMULATED, on)?.apply()
    mutableState.update { it.copy(simulated = on) }
  }

  /**
   * Speech takes a moment to start, so it is held ready for as long as reps can be said: while a
   * trainer is connected with the sound on.
   */
  private fun syncSpeaker() {
    val current = state.value
    if (current.connected && current.repSound) {
      if (repCount == null) {
        repCount = appContext?.let { context ->
          Speaker(context, loudness()?.sessionId ?: 0) { scope.launch { unduckAfter(DUCK_AFTER_MS) } }
        }
      }
    } else {
      counting?.cancel()
      repCount?.release()
      repCount = null
      unducking?.cancel()
      ducking?.release()
    }
  }

  private fun loudness(): Loudness? = loudness ?: appContext?.let(::Loudness)?.also { loudness = it }

  /** Plays the rep's chime at [level], lifting it and the count that follows as the level asks. */
  private fun chime(level: RepSoundLevel) {
    val loudness = loudness()
    loudness?.boost(level.boost)
    val sound = repSound ?: RepSound(loudness?.sessionId ?: 0).also { repSound = it }
    sound.play(level.chime)
  }

  /** Lowers other apps' audio now, and lets it back up after [ms] unless asked to again. */
  private fun duck(ms: Long) {
    val ducking = ducking ?: appContext?.let(::Ducking)?.also { ducking = it }
    ducking?.hold()
    unduckAfter(ms)
  }

  private fun unduckAfter(ms: Long) {
    unducking?.cancel()
    unducking = scope.launch {
      delay(ms)
      ducking?.release()
    }
  }

  /** Plays a rep's chime, then says the set's count. */
  private fun announceRep(reps: Int) {
    val level = state.value.repSoundLevel
    // Held until the count has been said; without speech, only for the chime.
    duck(if (repCount != null) DUCK_LONGEST_MS else CHIME_MS + DUCK_AFTER_MS)
    chime(level)
    counting?.cancel()
    counting = scope.launch {
      delay(COUNT_AFTER_CHIME_MS)
      repCount?.say(reps.toString(), level.speech)
    }
  }

  /**
   * Ends the set under way, keeping it in the history, and counts the next reps as a new set.
   * Sets also end whenever the resistance is released, and begin when it goes on.
   */
  fun startSet() {
    endSet()
    if (trainerRunning) sets.begin(System.currentTimeMillis())
  }

  /** Keeps the set under way in the history if it had reps, and starts the count over. */
  private fun endSet() {
    val current = state.value
    if (sets.end(counter.state, current.mode, current.weight, current.pounds, System.currentTimeMillis())) {
      mutableHistory.value = sets.records
    }
    counter.startSet()
    mutableWorkout.value = counter.state
  }

  /** Shows weights per cable or for both cables together; the trainer is not told. */
  fun setWeightView(view: WeightView) {
    preferences?.edit()?.putString(WEIGHT_VIEW, view.id)?.apply()
    mutableState.update { it.copy(weightView = view) }
  }

  fun hasPermissions(context: Context) = bluetoothPermissions.all {
    context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
  }

  /** Searches for a trainer and connects to the first found, or only to the one at [address]. */
  fun connect(context: Context, address: String? = null) {
    if (link != null) return
    if (!hasPermissions(context)) {
      mutableState.update { it.copy(connection = Connection.IDLE, problem = Problem.PERMISSION) }
      return
    }
    mutableState.update { it.copy(connection = Connection.SEARCHING, problem = null, fault = 0) }

    lateinit var created: Link
    val listener = object : Link.Listener {
      override fun onConnecting(name: String, address: String) {
        if (link !== created) return
        mutableState.update { it.copy(connection = Connection.CONNECTING, deviceName = name, address = address) }
      }

      override fun onReady() {
        if (link === created) startSession(created)
      }

      override fun onFrame(frame: ByteArray) {
        if (link !== created) return
        // A reply the app cannot read is dropped; it must not take the connection down with it.
        try {
          receive(frame)
        } catch (error: Exception) {
          Log.e(TAG, "Could not read a reply from the trainer", error)
        }
      }

      override fun onClosed(problem: Problem?) {
        if (link !== created) return
        link = null
        session?.cancel()
        weightChange?.cancel()
        endSet()
        mutableState.update { it.copy(connection = Connection.IDLE, problem = problem, running = false) }
        syncSpeaker()
      }
    }
    created = if (debuggable && state.value.simulated) {
      SimulatedLink(listener)
    } else {
      TrainerLink(context.applicationContext, listener, address)
    }
    link = created
    created.start()
  }

  /** Releases the motor before letting go, so nobody is left pulling against it. */
  fun disconnect() {
    val closing = link
    val wasConnected = state.value.connected
    link = null
    session?.cancel()
    weightChange?.cancel()
    queue.clear()
    endSet()
    // Even without a link, as when the state and the link have parted, this ends in "not connected".
    mutableState.update { it.copy(connection = Connection.IDLE, problem = null, running = false) }
    syncSpeaker()
    if (closing == null) return
    scope.launch {
      if (wasConnected) {
        // A busy link refuses a write; the release is worth another try before letting go.
        for (attempt in 0 until RELEASE_ATTEMPTS) {
          if (closing.write(Protocol.resistance(false))) break
          delay(RELEASE_RETRY_MS)
        }
      }
      delay(SEND_INTERVAL_MS)
      closing.close()
    }
  }

  /** Stopping goes out before anything else; starting is refused while the trainer reports an error. */
  fun setRunning(on: Boolean) {
    val current = state.value
    if (!current.connected) return
    if (on) {
      if (current.fault != 0) return
      queue.engage()
    } else {
      queue.release()
    }
    mutableState.update { it.copy(running = on) }
  }

  /**
   * The trainer only changes mode while released. It is released first whenever it is running, by
   * the app's account or its own, and engaged again only if the app had it running.
   */
  fun setMode(mode: Mode) {
    val current = state.value
    val info = info ?: return
    if (!current.connected || mode == current.mode || !info.modeSwitching) return
    val weight = clamp(weights.getValue(mode), info.range) ?: return
    // The mode's frame carries its own weight, so a weight change still waiting is dropped.
    weightChange?.cancel()
    queue.changeMode(
      Protocol.mode(mode, weight, info.range),
      release = current.running || trainerRunning,
      reengage = current.running
    )
    expect(weight)
    mutableState.update { it.copy(mode = mode, weight = weight) }
  }

  fun setWeight(value: Double) {
    val current = state.value
    val info = info ?: return
    if (!current.connected) return
    val weight = clamp(value, info.range) ?: return
    if (weight == current.weight) return
    weights[current.mode] = weight
    expect(weight)
    mutableState.update { it.copy(weight = weight) }
    val mode = current.mode
    weightChange?.cancel()
    weightChange = scope.launch {
      delay(WEIGHT_DEBOUNCE_MS)
      if (!state.value.connected || state.value.mode != mode) return@launch
      // A load carries its mode. With nothing waiting, a trainer running in another mode missed a
      // mode change, and this would change it under resistance; the screen takes its mode back.
      val trainerMode = lastLive?.mode
      if (queue.isEmpty && trainerRunning && trainerMode != null && trainerMode != mode) return@launch
      queue.load(Protocol.mode(mode, weight, info.range))
    }
  }

  private fun expect(weight: Double) {
    pendingWeight = weight
    pendingAttempts = 1
    // Sending restarts the wait; until then, the debounce and the queue come first.
    pendingUntil = SystemClock.elapsedRealtime() + WEIGHT_DEBOUNCE_MS + CONFIRM_MS
  }

  /** Moves to the next step up or down, snapping an off-grid weight onto the steps first. */
  fun stepWeight(direction: Int) {
    // One unit on each cable, or one unit in total (half on each) while weights show in total.
    val step = if (state.value.weightView == WeightView.TOTAL) WEIGHT_RESOLUTION else WEIGHT_STEP
    val steps = state.value.weight / step
    val next = if (direction > 0) floor(steps + 1e-6) + 1 else ceil(steps - 1e-6) - 1
    setWeight(next * step)
  }

  internal fun setOverlayVisible(visible: Boolean) {
    mutableState.update { it.copy(overlay = visible) }
  }

  /** Rounds to the app's half-unit resolution within the trainer's range; null for a non-number. */
  private fun clamp(value: Double, range: WeightRange) = if (value.isFinite()) {
    ((value / WEIGHT_RESOLUTION).roundToInt() * WEIGHT_RESOLUTION).coerceIn(range.min, range.max)
  } else {
    null
  }

  /** Lets go of a trainer the app should not control, before anything but questions was sent. */
  private fun fail(closing: Link, problem: Problem) {
    if (link !== closing) return
    val wasConnected = state.value.connected
    link = null
    session?.cancel()
    weightChange?.cancel()
    queue.clear()
    endSet()
    mutableState.update { it.copy(connection = Connection.IDLE, problem = problem, running = false) }
    syncSpeaker()
    // Once commands could have gone out, one release is tried, in case the link still carries it,
    // and given a send slot to go out before the link closes.
    if (!wasConnected) return closing.close()
    closing.write(Protocol.resistance(false))
    scope.launch {
      delay(SEND_INTERVAL_MS)
      closing.close()
    }
  }

  private fun startSession(link: Link) {
    weightChange?.cancel()
    queue.clear()
    layout = null
    info = null
    trainerRunning = false
    pendingWeight = null
    lastLive = null
    // Nothing is kept between connections, the weights each mode last had among it.
    Mode.entries.forEach { weights[it] = it.defaultWeight }
    counter.clear()
    mutableWorkout.value = counter.state
    sets.clear()
    mutableHistory.value = emptyList()
    session = scope.launch {
      for (attempt in 0 until 25) {
        if (info != null) break
        link.write(Protocol.deviceInfo())
        delay(DEVICE_INFO_INTERVAL_MS)
      }
      when (info?.supported) {
        null -> return@launch fail(link, Problem.LOST)
        false -> return@launch fail(link, Problem.UNSUPPORTED)
        true -> Unit
      }
      repeat(3) {
        link.write(Protocol.status())
        delay(STATUS_INTERVAL_MS)
      }
      mutableState.update { it.copy(connection = Connection.CONNECTED) }
      syncSpeaker()
      lastFrameAt = SystemClock.elapsedRealtime()
      var refusals = 0
      while (isActive) {
        // Anything unexpected ends the connection cleanly rather than leaving it connected and deaf.
        try {
          if (SystemClock.elapsedRealtime() - lastFrameAt > SILENCE_MS) {
            Log.w(TAG, "The trainer stopped answering")
            return@launch fail(link, Problem.LOST)
          }
          val command = queue.next()
          // An error can arrive after Start was pressed; the engage is dropped rather than sent.
          if (command?.kind == CommandQueue.Kind.ENGAGE && state.value.fault != 0) {
            mutableState.update { it.copy(running = false) }
            continue
          }
          val sent = link.write(command?.frame ?: Protocol.poll())
          if (command != null) {
            val bytes = command.frame.joinToString(" ") { "%02X".format(it) }
            Log.d(TAG, "${if (sent) "Sent" else "Refused"} ${command.kind}: $bytes")
          }
          refusals = if (sent) 0 else refusals + 1
          if (refusals >= MAX_REFUSALS) {
            Log.w(TAG, "The link refused $refusals writes in a row")
            return@launch fail(link, Problem.LOST)
          }
          if (command != null && sent) {
            val now = SystemClock.elapsedRealtime()
            settleUntil = now + SETTLE_MS
            if (command.kind == CommandQueue.Kind.LOAD) pendingUntil = now + CONFIRM_MS
          } else if (command != null) {
            queue.retry(command)
          }
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (error: Exception) {
          Log.e(TAG, "The session failed", error)
          return@launch fail(link, Problem.LOST)
        }
        delay(SEND_INTERVAL_MS)
      }
    }
  }

  private fun receive(raw: ByteArray) {
    lastFrameAt = SystemClock.elapsedRealtime()
    val frame = Protocol.unescape(raw)

    when (val reply = Protocol.parse(frame, layout)) {
      is Reply.DeviceInfo -> {
        if (info != null) return
        info = reply
        if (!reply.supported) return
        layout = reply.layout
        mutableState.update { it.copy(minWeight = reply.range.min, maxWeight = reply.range.max) }
      }
      is Reply.Status -> reply.pounds?.let { pounds -> mutableState.update { it.copy(pounds = pounds) } }
      is Reply.Live -> {
        if (reply != lastLive) Log.d(TAG, "Live: $reply")
        lastLive = reply
        val now = SystemClock.elapsedRealtime()
        // The resistance going on, by the app or the trainer's own button, begins a set, and
        // releasing it ends the set, which goes into the history.
        if (reply.running && !trainerRunning) {
          counter.startSet()
          sets.begin(System.currentTimeMillis())
        } else if (!reply.running && trainerRunning) {
          endSet()
        }
        if (counter.update(reply, now) && state.value.repSound) announceRep(counter.state.reps)
        mutableWorkout.value = counter.state
        trainerRunning = reply.running
        mutableState.update { it.copy(fault = reply.fault) }
        if (!queue.isEmpty || now < settleUntil) return
        val mode = reply.mode ?: state.value.mode
        val pending = pendingWeight
        if (pending != null) {
          val sameMode = mode == state.value.mode
          val range = info?.range
          when {
            sameMode && abs(reply.load - pending) < 0.05 -> pendingWeight = null
            now < pendingUntil -> {
              mutableState.update { it.copy(running = reply.running) }
              return
            }
            // Only the load is sent again, in the mode the trainer is already in, which is safe
            // while it runs. A mode change it missed is not repeated: that needs a release first.
            sameMode && range != null && pendingAttempts < WEIGHT_ATTEMPTS -> {
              Log.d(TAG, "Sending $pending again; the trainer reports ${reply.load}")
              queue.load(Protocol.mode(mode, pending, range))
              pendingAttempts += 1
              pendingUntil = now + CONFIRM_MS
              mutableState.update { it.copy(running = reply.running) }
              return
            }
            else -> pendingWeight = null
          }
        }
        if (reply.load > 0) weights[mode] = reply.load
        mutableState.update { it.copy(running = reply.running, mode = mode, weight = weights.getValue(mode)) }
      }
      null -> Unit
    }
  }
}
