package expo.modules.trainer

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid

/** A connection to a trainer that carries frames both ways. Callbacks arrive on the main thread. */
internal interface Link {
  interface Listener {
    /** A trainer was found and is being connected to: its name, and its Bluetooth address. */
    fun onConnecting(name: String, address: String)

    fun onReady()

    fun onFrame(frame: ByteArray)

    /** The link is finished; [problem] is null when it was closed on purpose. */
    fun onClosed(problem: Problem?)
  }

  fun start()

  /** Writes one frame. Returns false when the link is not ready for it. */
  fun write(frame: ByteArray): Boolean

  fun close()
}

/**
 * One BLE connection to a trainer: scans for the FFF0 service, or for the one trainer at [address],
 * connects, raises the MTU so live data frames arrive whole, and subscribes to FFF1. Every callback
 * is delivered on the main thread. The session timing (handshake and 300 ms polling) belongs to
 * [Trainer].
 */
@SuppressLint("MissingPermission") // Trainer checks the Bluetooth permissions before creating a link.
internal class TrainerLink(
  private val context: Context,
  private val listener: Link.Listener,
  private val address: String? = null
) : Link {
  private val main = Handler(Looper.getMainLooper())
  private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
  private val reader = FrameReader()
  private var gatt: BluetoothGatt? = null
  private var write: BluetoothGattCharacteristic? = null
  private var scanning = false
  private var ready = false
  private var closed = false
  private var attempts = 0
  private var deviceName: String? = null

  private val scanTimeout = Runnable { finish(Problem.NOT_FOUND) }

  /** A callback Android never makes would otherwise leave the app connecting until cancelled. */
  private val setupTimeout = Runnable { finish(Problem.LOST) }

  private val scanCallback = object : ScanCallback() {
    override fun onScanResult(callbackType: Int, result: ScanResult) {
      val name = result.scanRecord?.deviceName ?: result.device.name
      // Gyms are full of fitness machines that advertise FTMS; only the trainers also offer FFF0
      // or are named P1 (P1 MAX, P1 Plus).
      val advertisesTrainer = result.scanRecord?.serviceUuids?.contains(ParcelUuid(Protocol.SERVICE)) == true
      if (address == null && !advertisesTrainer && name?.startsWith("P1", ignoreCase = true) != true) return
      main.post { if (scanning) connect(result.device, name) }
    }

    override fun onScanFailed(errorCode: Int) {
      main.post { finish(Problem.NOT_FOUND) }
    }
  }

  override fun start() {
    val adapter = adapter
    if (adapter == null || !adapter.isEnabled) {
      finish(Problem.BLUETOOTH_OFF)
      return
    }
    val scanner = adapter.bluetoothLeScanner ?: return finish(Problem.BLUETOOTH_OFF)
    // A scan for one address also runs with the screen off, when Android stops unfiltered ones.
    val filters = if (address != null) {
      listOf(ScanFilter.Builder().setDeviceAddress(address).build())
    } else {
      listOf(Protocol.SERVICE, Protocol.FTMS_SERVICE).map {
        ScanFilter.Builder().setServiceUuid(ParcelUuid(it)).build()
      }
    }
    val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
    scanning = true
    scanner.startScan(filters, settings, scanCallback)
    main.postDelayed(scanTimeout, SCAN_TIMEOUT_MS)
  }

  /** Writes one frame without response. Returns false when the link is not ready for it. */
  override fun write(frame: ByteArray): Boolean {
    val gatt = gatt ?: return false
    val characteristic = write ?: return false
    if (!ready) return false

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      gatt.writeCharacteristic(characteristic, frame, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) ==
        BluetoothGatt.GATT_SUCCESS
    } else {
      @Suppress("DEPRECATION")
      characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
      @Suppress("DEPRECATION")
      characteristic.value = frame
      @Suppress("DEPRECATION")
      gatt.writeCharacteristic(characteristic)
    }
  }

  override fun close() = finish(null)

  private fun stopScan() {
    if (!scanning) return
    scanning = false
    main.removeCallbacks(scanTimeout)
    if (adapter?.isEnabled == true) adapter.bluetoothLeScanner?.stopScan(scanCallback)
  }

  private fun connect(device: BluetoothDevice, name: String?) {
    stopScan()
    deviceName = name ?: deviceName
    listener.onConnecting(deviceName ?: device.address, device.address)
    attempts += 1
    main.removeCallbacks(setupTimeout)
    main.postDelayed(setupTimeout, SETUP_TIMEOUT_MS)
    gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
  }

  private fun finish(problem: Problem?) {
    if (closed) return
    closed = true
    ready = false
    stopScan()
    main.removeCallbacks(setupTimeout)
    gatt?.disconnect()
    gatt?.close()
    gatt = null
    listener.onClosed(problem)
  }

  private val gattCallback = object : BluetoothGattCallback() {
    override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
      main.post {
        if (closed || gatt != this@TrainerLink.gatt) return@post
        when {
          // Without an MTU callback, carry on with the default MTU.
          newState == BluetoothProfile.STATE_CONNECTED -> if (!gatt.requestMtu(MTU)) gatt.discoverServices()
          // Android often fails a first connection with status 133; one more try usually works.
          !ready && attempts < 2 -> {
            val device = gatt.device
            gatt.close()
            this@TrainerLink.gatt = null
            connect(device, null)
          }
          else -> finish(Problem.LOST)
        }
      }
    }

    override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
      main.post { if (!closed) gatt.discoverServices() }
    }

    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
      main.post {
        if (closed) return@post
        val service = gatt.getService(Protocol.SERVICE)
        val notify = service?.getCharacteristic(Protocol.NOTIFY)
        write = service?.getCharacteristic(Protocol.WRITE)
        val descriptor = notify?.getDescriptor(Protocol.CLIENT_CONFIG)
        if (notify == null || write == null || descriptor == null) {
          finish(Problem.NOT_FOUND)
          return@post
        }
        gatt.setCharacteristicNotification(notify, true)
        val enable = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          gatt.writeDescriptor(descriptor, enable)
        } else {
          @Suppress("DEPRECATION")
          descriptor.value = enable
          @Suppress("DEPRECATION")
          gatt.writeDescriptor(descriptor)
        }
      }
    }

    override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
      main.post {
        if (closed || ready) return@post
        if (status != BluetoothGatt.GATT_SUCCESS) {
          finish(Problem.LOST)
          return@post
        }
        ready = true
        main.removeCallbacks(setupTimeout)
        listener.onReady()
      }
    }

    override fun onCharacteristicChanged(
      gatt: BluetoothGatt,
      characteristic: BluetoothGattCharacteristic,
      value: ByteArray
    ) {
      val copy = value.copyOf()
      main.post { if (!closed) reader.feed(copy).forEach(listener::onFrame) }
    }

    @Deprecated("Called before Android 13")
    override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
      @Suppress("DEPRECATION")
      onCharacteristicChanged(gatt, characteristic, characteristic.value ?: return)
    }
  }

  private companion object {
    const val SCAN_TIMEOUT_MS = 12_000L

    /** From asking for the connection to the trainer's notifications being on. */
    const val SETUP_TIMEOUT_MS = 20_000L

    /** Live data frames are 40+ bytes; the default 23-byte MTU would cut them up. */
    const val MTU = 185
  }
}
