package expo.modules.trainer

import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * What Android wakes as the saved trainer turns on or off ([TrainerWake]), with the app closed or
 * not. Being a companion app's service is what allows the trainer's service to start, and the app
 * to open, from the background. Android 12 and later.
 */
@RequiresApi(Build.VERSION_CODES.S)
class TrainerWakeService : CompanionDeviceService() {
  // Android 12 calls these; later versions call the ones below, which would otherwise call them too.
  @Deprecated("Android 12's callback")
  override fun onDeviceAppeared(address: String) = TrainerWake.onAppeared(this, address)

  @Deprecated("Android 12's callback")
  override fun onDeviceDisappeared(address: String) = TrainerWake.onDisappeared(address)

  @Deprecated("Android 13 to 15's callback")
  @RequiresApi(Build.VERSION_CODES.TIRAMISU)
  override fun onDeviceAppeared(associationInfo: AssociationInfo) {
    associationInfo.deviceMacAddress?.let { TrainerWake.onAppeared(this, it.toString()) }
  }

  @Deprecated("Android 13 to 15's callback")
  @RequiresApi(Build.VERSION_CODES.TIRAMISU)
  override fun onDeviceDisappeared(associationInfo: AssociationInfo) {
    associationInfo.deviceMacAddress?.let { TrainerWake.onDisappeared(it.toString()) }
  }

  @RequiresApi(Build.VERSION_CODES.BAKLAVA)
  override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
    // Only the trainer's own signal coming and going; a connection to it is the app's own.
    val appeared = when (event.event) {
      DevicePresenceEvent.EVENT_BLE_APPEARED -> true
      DevicePresenceEvent.EVENT_BLE_DISAPPEARED -> false
      else -> return
    }
    val manager = getSystemService(CompanionDeviceManager::class.java) ?: return
    val address = manager.myAssociations.firstOrNull { it.id == event.associationId }?.deviceMacAddress?.toString() ?: return
    if (appeared) TrainerWake.onAppeared(this, address) else TrainerWake.onDisappeared(address)
  }
}
