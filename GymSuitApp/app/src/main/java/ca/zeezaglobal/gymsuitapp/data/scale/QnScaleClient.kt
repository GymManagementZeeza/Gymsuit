package ca.zeezaglobal.gymsuitapp.data.scale

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

sealed interface ScaleState {
    data object Searching : ScaleState
    data object Connecting : ScaleState
    data object StepOn : ScaleState
    data class Measuring(val kg: Double) : ScaleState
    data class Done(val kg: Double) : ScaleState
    data class Failed(val message: String) : ScaleState
}

/**
 * Finds a QN-protocol scale, connects and reports one weigh-in. No pairing is
 * needed. Collect [weighIn] to start; cancelling the collection disconnects.
 */
class QnScaleClient(private val context: Context) {

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    val isBluetoothOn: Boolean get() = adapter?.isEnabled == true

    @SuppressLint("MissingPermission") // The caller requests requiredPermissions first.
    fun weighIn(): Flow<ScaleState> = callbackFlow {
        val handler = Handler(Looper.getMainLooper())
        val protocol = QnScaleProtocol()
        // Android allows one GATT operation at a time.
        val operations = ArrayDeque<(BluetoothGatt) -> Boolean>()
        var busy = false
        var gatt: BluetoothGatt? = null
        var writer: BluetoothGattCharacteristic? = null
        var timeWriter: BluetoothGattCharacteristic? = null
        var scanCallback: ScanCallback? = null
        var finished = false
        var lastKg = 0.0
        var repeats = 0

        fun stopScan() {
            scanCallback?.let { adapter?.bluetoothLeScanner?.stopScan(it) }
            scanCallback = null
        }

        fun finish(state: ScaleState) {
            if (finished) return
            finished = true
            handler.removeCallbacksAndMessages(null)
            stopScan()
            trySend(state)
            close()
        }

        fun timeout(millis: Long, message: String) {
            handler.removeCallbacksAndMessages(TIMEOUT)
            handler.postAtTime(
                { finish(ScaleState.Failed(message)) },
                TIMEOUT, SystemClock.uptimeMillis() + millis
            )
        }

        fun runNext() {
            val g = gatt ?: return
            while (!busy) {
                val next = operations.removeFirstOrNull() ?: return
                busy = next(g)
            }
        }

        fun operationDone() {
            busy = false
            runNext()
        }

        fun write(target: BluetoothGattCharacteristic, value: ByteArray) {
            operations.add { g ->
                val type =
                    if (target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                Log.d(TAG, "-> ${value.hex()}")
                if (Build.VERSION.SDK_INT >= 33) {
                    g.writeCharacteristic(target, value, type) == 0
                } else {
                    @Suppress("DEPRECATION")
                    run {
                        target.writeType = type
                        target.value = value
                        g.writeCharacteristic(target)
                    }
                }
            }
        }

        fun subscribe(source: BluetoothGattCharacteristic) {
            operations.add { g ->
                g.setCharacteristicNotification(source, true)
                val descriptor = source.getDescriptor(CLIENT_CONFIG) ?: return@add false
                val value =
                    if (source.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                if (Build.VERSION.SDK_INT >= 33) {
                    g.writeDescriptor(descriptor, value) == 0
                } else {
                    @Suppress("DEPRECATION")
                    run {
                        descriptor.value = value
                        g.writeDescriptor(descriptor)
                    }
                }
            }
        }

        fun onFrame(frame: ByteArray) {
            if (finished) return
            Log.d(TAG, "<- ${frame.hex()}")
            val result = protocol.handle(frame)
            result.replies.forEach { reply ->
                // The 5-byte time push has its own characteristic on FFE0 scales.
                val target = if (reply[0] == 0x02.toByte()) timeWriter ?: writer else writer
                target?.let { write(it, reply) }
            }
            runNext()

            val reading = result.reading ?: return
            if (reading.kg < MIN_KG) return
            repeats = if (reading.kg == lastKg) repeats + 1 else 1
            lastKg = reading.kg
            if (reading.stable) {
                // Let the acknowledgement go out before disconnecting.
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({ finish(ScaleState.Done(reading.kg)) }, 300)
                return
            }
            trySend(ScaleState.Measuring(reading.kg))
            // Fallback for firmware without a stability flag: the same value
            // several times, then nothing different for a few seconds.
            handler.removeCallbacksAndMessages(SETTLE)
            if (repeats >= 3) {
                handler.postAtTime(
                    { finish(ScaleState.Done(reading.kg)) },
                    SETTLE, SystemClock.uptimeMillis() + 3_000
                )
            }
            timeout(30_000, "The scale stopped sending readings. Step on again and retry.")
        }

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                Log.d(TAG, "Connection state=$newState status=$status")
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    g.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    val last = lastKg
                    finish(
                        if (repeats >= 3) ScaleState.Done(last)
                        else ScaleState.Failed("The scale disconnected before the weight settled. Try again.")
                    )
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                g.services.forEach { service ->
                    Log.d(TAG, "Service ${service.uuid}: " + service.characteristics.joinToString {
                        "${it.uuid} props=${it.properties}"
                    })
                }
                fun find(service: Int, characteristic: Int) =
                    g.getService(uuid(service))?.getCharacteristic(uuid(characteristic))

                val sources = listOfNotNull(find(0xFFE0, 0xFFE1), find(0xFFE0, 0xFFE2), find(0xFFF0, 0xFFF1))
                writer = find(0xFFF0, 0xFFF2) ?: find(0xFFE0, 0xFFE3)
                timeWriter = find(0xFFE0, 0xFFE4)
                if (sources.isEmpty() || writer == null) {
                    finish(ScaleState.Failed("This scale uses a protocol the app does not support yet."))
                    return
                }
                sources.forEach(::subscribe)
                runNext()
                trySend(ScaleState.StepOn)
                timeout(30_000, "No reading received. Step on the scale and try again.")
            }

            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) =
                operationDone()

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) =
                operationDone()

            override fun onCharacteristicChanged(
                g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray
            ) = onFrame(value)

            @Deprecated("Called below Android 13")
            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) =
                onFrame(c.value.copyOf())
        }

        fun connect(device: BluetoothDevice) {
            stopScan()
            trySend(ScaleState.Connecting)
            timeout(15_000, "Could not connect to the scale. Close other scale apps and try again.")
            gatt = device.connectGatt(
                context, false, callback,
                BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, handler
            )
        }

        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            finish(ScaleState.Failed("Turn on Bluetooth and try again."))
        } else {
            trySend(ScaleState.Searching)
            var sawLiveBroadcast = false
            val found = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    if (scanCallback == null) return // already connecting
                    val name = result.scanRecord?.deviceName ?: result.device.name
                    val services = result.scanRecord?.serviceUuids.orEmpty()

                    // Broadcast scales: the weight is in the advertisement, no connection.
                    val raw = result.scanRecord?.bytes
                    val broadcast = raw?.let { BroadcastScaleParser.parse(it, result.device.address) }
                    if (broadcast != null) {
                        Log.d(TAG, "Broadcast ${broadcast.kg} kg final=${broadcast.final}")
                        if (broadcast.kg < MIN_KG) return
                        // Only trust a final value we watched being measured, so a
                        // reading left over from an earlier weigh-in is not reused.
                        if (broadcast.final && sawLiveBroadcast) {
                            finish(ScaleState.Done(broadcast.kg))
                        } else if (!broadcast.final) {
                            sawLiveBroadcast = true
                            trySend(ScaleState.Measuring(broadcast.kg))
                            timeout(30_000, "The scale stopped sending readings. Step on again and retry.")
                        }
                        return
                    }
                    if (isScale(name, services)) connect(result.device)
                }

                override fun onScanFailed(errorCode: Int) {
                    finish(ScaleState.Failed("Bluetooth search failed (code $errorCode). Try again."))
                }
            }
            scanCallback = found
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            timeout(
                20_000,
                if (Build.VERSION.SDK_INT < 31) "No scale found. Turn on Location, step on the scale and try again."
                else "No scale found. Step on the scale to wake it, then try again."
            )
            scanner.startScan(null, settings, found)
        }

        awaitClose {
            handler.removeCallbacksAndMessages(null)
            stopScan()
            gatt?.disconnect()
            gatt?.close()
        }
    }

    private fun isScale(name: String?, services: List<ParcelUuid>): Boolean {
        val lower = name?.lowercase().orEmpty()
        if (NAMES.any { it in lower }) return true
        val advertised = services.map { it.uuid }
        return uuid(0xAE00) in advertised && (uuid(0xFFE0) in advertised || uuid(0xFFF0) in advertised)
    }

    companion object {
        private const val TAG = "QnScale"
        private const val MIN_KG = 5.0
        private val NAMES = listOf("qn-scale", "tracky")
        private val TIMEOUT = Any()
        private val SETTLE = Any()
        private val CLIENT_CONFIG = uuid(0x2902)

        val requiredPermissions: Array<String> =
            if (Build.VERSION.SDK_INT >= 31) {
                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            }

        private fun uuid(short: Int): UUID =
            UUID.fromString(String.format("%08x-0000-1000-8000-00805f9b34fb", short))

        private fun ByteArray.hex() = joinToString(" ") { "%02X".format(it) }
    }
}
