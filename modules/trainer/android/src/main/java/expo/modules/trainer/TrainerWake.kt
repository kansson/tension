package expo.modules.trainer

import android.app.Activity
import android.bluetooth.le.ScanFilter
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The one trainer the app keeps, so that it can connect by itself as that trainer turns on. */
data class SavedTrainer(val address: String, val name: String) {
  fun toMap(): Map<String, Any?> = mapOf("address" to address, "name" to name)
}

/** What the app shows as it connects to the saved trainer by itself. */
enum class OpenOnConnect(val id: String) {
  /** Nothing: the trainer is connected, and its notification says so. */
  OFF("off"),
  APP("app"),
  /** The floating controls, over whatever is on screen. */
  CONTROLS("controls"),
  /** The floating controls as their bubble. */
  MINIMISED("minimised");

  companion object {
    fun fromId(id: String?) = entries.firstOrNull { it.id == id }
  }
}

/** The saved trainer and what the app does about it, as Settings shows it. */
data class WakeState(
  /** Whether the phone can watch for a trainer for the app (Android 12 and later). */
  val supported: Boolean = false,
  val trainer: SavedTrainer? = null,
  /** What opens as the app connects to the saved trainer by itself. */
  val open: OpenOnConnect = OpenOnConnect.OFF,
  /** The trainer the user chose not to save, which is not offered again by itself. */
  val declined: String? = null
) {
  fun toMap(): Map<String, Any?> = mapOf(
    "supported" to supported,
    "trainer" to trainer?.toMap(),
    "open" to open.id,
    "declined" to declined
  )
}

/** What became of saving a trainer. */
internal enum class SaveResult(val id: String) {
  SAVED("saved"),
  /** Declined in Android's dialog, or the trainer was not found while Android looked for it. */
  NOT_SAVED("notSaved"),
  /** A trainer is being saved already. */
  BUSY("busy"),
  /** The phone cannot watch for a trainer, or none is connected. */
  UNAVAILABLE("unavailable")
}

/**
 * Connect automatically. One trainer is saved at a time, by linking it to the app as a companion
 * device ([CompanionDeviceManager]), which Android confirms once in its own dialog. Android then
 * watches for the trainer itself, at no cost to the app, and wakes [TrainerWakeService] as it turns
 * on: the app connects to it, and opens what the user chose ([OpenOnConnect]). A trainer forgotten
 * or replaced is unlinked. Android 12 and later. Main thread only.
 */
internal object TrainerWake {
  private val main = Handler(Looper.getMainLooper())
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val mutableState = MutableStateFlow(WakeState())
  val state: StateFlow<WakeState> = mutableState.asStateFlow()

  private var context: Context? = null
  private var preferences: SharedPreferences? = null

  /** The trainer being saved, and who waits to hear how it went. */
  private var saving: Saving? = null

  /**
   * Set when a connection ends on purpose, such as with Disconnect: the trainer is still on and
   * shows up again at once, which must not open the app. Cleared once Android has lost sight of
   * the trainer, so the next time it turns on counts.
   */
  private var letGo = false

  private class Saving(val trainer: SavedTrainer, val done: (SaveResult) -> Unit)

  /** Whether the phone can watch for a trainer for the app. */
  fun supported(context: Context) =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
      context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)

  /**
   * Reads what was saved. The app, the service and [TrainerWakeService] each call it, as any of
   * them can start the process; only the first call reads.
   */
  fun restore(context: Context) {
    if (this.context != null) return
    val application = context.applicationContext
    this.context = application
    Trainer.restore(application)
    val saved = application.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    preferences = saved
    val address = saved.getString(ADDRESS, null)
    mutableState.value = WakeState(
      supported = supported(application),
      trainer = address?.let { SavedTrainer(it, saved.getString(NAME, null) ?: it) },
      open = OpenOnConnect.fromId(saved.getString(OPEN, null)) ?: OpenOnConnect.OFF,
      declined = saved.getString(DECLINED, null)
    )
    sync()

    var previous = Trainer.state.value
    scope.launch {
      Trainer.state.collect { trainer ->
        // The saved trainer let go of on purpose, not lost: it is still on. Saving lets go of it
        // for Android's dialog, and a search or another trainer cancelled leaves it out of it.
        val wasSaved = previous.connected &&
          previous.address.equals(state.value.trainer?.address, ignoreCase = true)
        if (wasSaved && saving == null && trainer.connection == Connection.IDLE && trainer.problem == null) {
          letGo = true
        }
        previous = trainer
      }
    }
  }

  /**
   * Saves the connected trainer in place of any saved before, which Android confirms in a dialog
   * over [activity]. Android looks for the trainer while asking, and a connected trainer is silent,
   * so the app lets go of it meanwhile and connects again once Android has answered.
   */
  fun save(activity: Activity, done: (SaveResult) -> Unit) {
    restore(activity)
    val connected = Trainer.state.value
    val address = connected.address
    if (!connected.connected || address == null) return done(SaveResult.UNAVAILABLE)
    val trainer = SavedTrainer(address, connected.deviceName ?: address)
    // The simulated trainer is no device Android could watch for; it is saved as it is, so the
    // screens around a saved trainer can be tried without one.
    if (address == SIMULATED_ADDRESS) {
      keep(trainer)
      return done(SaveResult.SAVED)
    }
    val manager = manager() ?: return done(SaveResult.UNAVAILABLE)
    if (saving != null) return done(SaveResult.BUSY)
    if (associations(manager).any { it.address == address.uppercase() }) {
      keep(trainer)
      return done(SaveResult.SAVED)
    }
    saving = Saving(trainer, done)
    Trainer.disconnect()
    // Android's dialog may never answer, as when the app reloads under it: give up in the end.
    main.postDelayed(giveUp, SAVE_TIMEOUT_MS)
    val filter = BluetoothLeDeviceFilter.Builder()
      .setScanFilter(ScanFilter.Builder().setDeviceAddress(address).build())
      .build()
    val request = AssociationRequest.Builder().addDeviceFilter(filter).setSingleDevice(true).build()
    val callback = object : CompanionDeviceManager.Callback() {
      // Android 12 hands over its dialog here, later versions in onAssociationPending.
      @Deprecated("Android 12's callback")
      override fun onDeviceFound(sender: IntentSender) = confirm(activity, sender)

      override fun onAssociationPending(sender: IntentSender) = confirm(activity, sender)

      override fun onAssociationCreated(association: AssociationInfo) = finish()

      override fun onFailure(error: CharSequence?) = finish()
    }
    runCatching { manager.associate(request, callback, main) }.onFailure { finish() }
  }

  private fun confirm(activity: Activity, sender: IntentSender) {
    runCatching { activity.startIntentSenderForResult(sender, REQUEST_SAVE, null, 0, 0, 0) }
      .onFailure { finish() }
  }

  /**
   * Android's dialog closed: [TrainerModule] passes its result on. Confirmed, the link may only be
   * made a moment later ([CompanionDeviceManager.Callback.onAssociationCreated]): it waits for it.
   */
  fun onSaveResult(resultCode: Int) {
    if (saving == null) return
    if (resultCode != Activity.RESULT_OK) return finish()
    main.removeCallbacks(giveUp)
    main.postDelayed(giveUp, CONFIRMED_WAIT_MS)
  }

  private val giveUp = Runnable { finish() }

  /** Ends the saving: the trainer is saved if Android now links it, and connected to again. */
  private fun finish() {
    val pending = saving ?: return
    saving = null
    main.removeCallbacks(giveUp)
    val linked = manager()?.let { manager ->
      associations(manager).any { it.address == pending.trainer.address.uppercase() }
    } == true
    if (linked) keep(pending.trainer) else sync()
    // Letting go of the trainer to save it was not the user's doing.
    letGo = false
    context?.let { TrainerService.connect(it, pending.trainer.address) }
    pending.done(if (linked) SaveResult.SAVED else SaveResult.NOT_SAVED)
  }

  /** [trainer] is the saved one from now on, connected to as it turns on; links to any other go. */
  private fun keep(trainer: SavedTrainer) {
    preferences?.edit()
      ?.putString(ADDRESS, trainer.address)
      ?.putString(NAME, trainer.name)
      ?.remove(DECLINED)
      ?.apply()
    mutableState.update { it.copy(trainer = trainer, declined = null) }
    sync()
  }

  /** Chooses what opens as the app connects to the saved trainer by itself. */
  fun setOpen(open: OpenOnConnect) {
    preferences?.edit()?.putString(OPEN, open.id)?.apply()
    mutableState.update { it.copy(open = open) }
  }

  /**
   * Forgets the saved trainer: Android stops watching for it and unlinks it. Saving it is not
   * offered again by itself, as it would be at once while it is still connected.
   */
  fun forget() {
    val forgotten = state.value.trainer?.address ?: return
    preferences?.edit()?.remove(ADDRESS)?.remove(NAME)?.putString(DECLINED, forgotten)?.apply()
    mutableState.update { it.copy(trainer = null, declined = forgotten) }
    sync()
  }

  /** The user chose not to save the trainer at [address]: it is not offered again by itself. */
  fun decline(address: String) {
    preferences?.edit()?.putString(DECLINED, address)?.apply()
    mutableState.update { it.copy(declined = address) }
  }

  /**
   * Has Android watch for the saved trainer; links to any other trainer, such as one forgotten or
   * replaced, go.
   */
  private fun sync() {
    val manager = manager() ?: return
    val saved = state.value.trainer?.address?.uppercase()
    associations(manager).forEach { association ->
      if (association.address != saved) {
        unlink(manager, association)
      } else {
        // Asking again is harmless: Android watches for each address once.
        runCatching { observe(manager, association.address) }
      }
    }
  }

  /**
   * Android saw [address] turn on: if it is the saved trainer and nothing is connected, the app
   * connects to it and opens what the user chose. Not when the trainer only shows up again after
   * the user let go of it.
   */
  fun onAppeared(context: Context, address: String) {
    restore(context)
    val current = state.value
    val saved = current.trainer ?: return
    if (!saved.address.equals(address, ignoreCase = true)) return
    // Each way out says why in the log: this runs with the app closed, where nothing else shows it.
    val connection = Trainer.state.value.connection
    val ignored = when {
      letGo -> "the user let go of it and it has not been out of sight since"
      saving != null -> "it is being saved"
      connection != Connection.IDLE -> "the app is already ${connection.id}"
      !Trainer.hasPermissions(context) -> "Bluetooth is not allowed"
      else -> null
    }
    if (ignored != null) {
      Log.i(TAG, "The saved trainer turned on; ignored, as $ignored")
      return
    }
    Log.i(TAG, "The saved trainer turned on: connecting, opening ${current.open.id}")
    TrainerService.connect(context, saved.address)
    when (current.open) {
      OpenOnConnect.OFF -> Unit
      OpenOnConnect.APP -> openApp(context)
      // Without the permission to draw over other apps, the app opens in the controls' place.
      OpenOnConnect.CONTROLS, OpenOnConnect.MINIMISED -> {
        val shown = TrainerService.showOverlay(context, minimised = current.open == OpenOnConnect.MINIMISED)
        if (!shown) {
          Log.i(TAG, "The floating controls could not be shown; opening the app instead")
          openApp(context)
        }
      }
    }
  }

  private fun openApp(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    try {
      context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (refused: RuntimeException) {
      // The trainer is connected all the same; its notification opens the app.
      Log.w(TAG, "Android refused to open the app from the background", refused)
    }
  }

  /** Android lost sight of [address]: the next time it shows up, it has turned on again. */
  fun onDisappeared(address: String) {
    if (!state.value.trainer?.address.equals(address, ignoreCase = true)) return
    Log.i(TAG, "The saved trainer is out of sight")
    letGo = false
  }

  private data class Association(val id: Int, val address: String)

  private fun manager(): CompanionDeviceManager? {
    val context = context ?: return null
    if (!supported(context)) return null
    return context.getSystemService(CompanionDeviceManager::class.java)
  }

  @Suppress("DEPRECATION")
  private fun associations(manager: CompanionDeviceManager): List<Association> =
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        manager.myAssociations.mapNotNull { info ->
          info.deviceMacAddress?.toString()?.uppercase()?.let { Association(info.id, it) }
        }
      } else {
        manager.associations.map { Association(-1, it.uppercase()) }
      }
    }.getOrDefault(emptyList())

  @Suppress("DEPRECATION")
  @RequiresApi(Build.VERSION_CODES.S)
  private fun observe(manager: CompanionDeviceManager, address: String) =
    manager.startObservingDevicePresence(address)

  @Suppress("DEPRECATION")
  private fun unlink(manager: CompanionDeviceManager, association: Association) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      runCatching { manager.stopObservingDevicePresence(association.address) }
    }
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        manager.disassociate(association.id)
      } else {
        manager.disassociate(association.address)
      }
    }
  }

  private const val TAG = "Trainer"
  private const val PREFERENCES = "trainer-wake"
  private const val ADDRESS = "address"
  private const val NAME = "name"
  private const val OPEN = "open"
  private const val DECLINED = "declined"

  /** The request code of Android's dialog linking the trainer. */
  const val REQUEST_SAVE = 0x5452

  /** How long Android's dialog may take, looking for the trainer and waiting for an answer. */
  private const val SAVE_TIMEOUT_MS = 180_000L

  /** How long a confirmed link may take to be made. */
  private const val CONFIRMED_WAIT_MS = 2_000L
}
