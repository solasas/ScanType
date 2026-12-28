package com.example.barcodekb

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * A Bluetooth Low Energy keyboard (HID over GATT), for phones whose maker removed the normal
 * Bluetooth keyboard service. The laptop always starts the connection.
 *
 * The keyboard must never disappear while a laptop is connected: macOS then remembers the phone
 * as "not a keyboard". So one keyboard is kept for as long as the process lives, whatever screens
 * come and go, and the link is dropped whenever the app leaves the screen.
 */
@SuppressLint("MissingPermission") // permissions are requested in MainActivity
class BleKeyboard private constructor(private val context: Context) : LaptopKeyboard {

    private var onState: (KeyboardState) -> Unit = {}

    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? = manager?.adapter
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val saved = context.getSharedPreferences("ble_keyboard", Context.MODE_PRIVATE)
    private val delivered = Semaphore(0)
    @Volatile private var deliveredOk = false

    private var server: BluetoothGattServer? = null
    private var input: BluetoothGattCharacteristic? = null
    private val pending = ArrayDeque<BluetoothGattService>()
    private var laptop: BluetoothDevice? = null
    private var visible = false
    private var servicesReady = false
    private var advertising = false
    private var started = false
    private var linked: BluetoothDevice? = null
    private var reminded = false
    private var freshLinks = 0

    private val bluetoothSwitch = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    closeServer()
                    onState(KeyboardState.BluetoothOff)
                }
                BluetoothAdapter.STATE_ON -> if (visible) open()
            }
        }
    }

    override fun start() {
        if (started) return
        started = true
        context.registerReceiver(bluetoothSwitch, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    override fun show() {
        visible = true
        freshLinks = 0
        open()
    }

    override fun hide() {
        visible = false
        stopAdvertising()
        main.removeCallbacks(remind)
        (laptop ?: linked)?.let { dropLink(it) }
        laptop = null
    }

    override fun retry() {
        closeServer()
        open()
    }

    private fun open() {
        when {
            adapter == null -> onState(KeyboardState.Unsupported)
            !adapter.isEnabled -> onState(KeyboardState.BluetoothOff)
            adapter.bluetoothLeAdvertiser == null -> onState(KeyboardState.Unsupported)
            servicesReady -> advertise()
            server == null -> {
                onState(KeyboardState.Starting)
                dropLeftoverLinks { if (visible && server == null) openServer() }
            }
        }
    }

    /** A link from a run that ended abruptly must go before the keyboard is added again. */
    private fun dropLeftoverLinks(next: () -> Unit) {
        val known = saved.getStringSet(KEY_LAPTOPS, emptySet()).orEmpty()
        fun left() = manager?.getConnectedDevices(BluetoothProfile.GATT).orEmpty().filter { it.address in known }
        val stale = left()
        if (stale.isEmpty()) { next(); return }
        stale.forEach { dropLink(it) }
        var polls = 0
        fun poll() {
            if (left().isEmpty() || polls++ >= 12) next() else main.postDelayed({ poll() }, 250)
        }
        main.postDelayed({ poll() }, 250)
    }

    /** Asks for the Low Energy link by name; the server's own call can drop the wrong one. */
    private fun dropLink(device: BluetoothDevice) {
        server?.cancelConnection(device)
        device.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, state: Int) {
                if (state == BluetoothProfile.STATE_CONNECTED) gatt.disconnect() else gatt.close()
            }
        }, BluetoothDevice.TRANSPORT_LE)
    }

    private fun openServer() {
        val opened = manager?.openGattServer(context, callback)
        if (opened == null) { onState(KeyboardState.NotRegistered); return }
        server = opened
        pending.clear()
        // No battery service: macOS then sets up a second keyboard on reconnect and doubles characters
        pending += listOf(hidService(), deviceInfoService())
        opened.addService(pending.removeFirst())
    }

    private fun closeServer() {
        stopAdvertising()
        main.removeCallbacks(remind)
        servicesReady = false
        laptop = null
        server?.close()
        server = null
    }

    /**
     * A laptop that linked up but never started listening remembers this phone without a keyboard.
     * Android announces the change as soon as the link is up, which macOS is not ready for and
     * ignores. Adding or removing a small service makes Android announce it again. macOS only takes
     * notice on a link made since it last looked, so if that fails, start again with a fresh link.
     */
    private val remind = Runnable {
        val gatt = server
        val device = linked
        if (!visible || !servicesReady || laptop != null || gatt == null || device == null) return@Runnable
        when {
            // While the user is still accepting the pairing, this would interrupt it
            device.bondState != BluetoothDevice.BOND_BONDED -> remindLater()
            !reminded -> {
                reminded = true
                Log.i(TAG, "Laptop has not found the keyboard, sending a reminder")
                val marker = gatt.getService(MARKER)
                if (marker != null) gatt.removeService(marker)
                else gatt.addService(BluetoothGattService(MARKER, BluetoothGattService.SERVICE_TYPE_PRIMARY))
                remindLater()
            }
            else -> freshLink(device)
        }
    }

    private fun freshLink(device: BluetoothDevice) {
        if (freshLinks >= MAX_FRESH_LINKS) return
        freshLinks++
        Log.i(TAG, "Asking the laptop to connect again")
        dropLink(device)
    }

    private fun remindLater() {
        main.removeCallbacks(remind)
        main.postDelayed(remind, REMIND_AFTER_MS)
    }

    private fun advertise() {
        // The laptop may still be connected when one screen replaces another
        onState(laptop?.let { KeyboardState.Connected(it.label()) } ?: KeyboardState.Waiting(adapter?.name.orEmpty()))
        if (advertising) return
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .build()
        val data = AdvertiseData.Builder().addServiceUuid(ParcelUuid(uuid(HID_SERVICE))).build()
        val scanReply = AdvertiseData.Builder().setIncludeDeviceName(true).build()
        advertising = true
        adapter?.bluetoothLeAdvertiser?.startAdvertising(settings, data, scanReply, advertiseCallback)
    }

    private fun stopAdvertising() {
        if (!advertising) return
        advertising = false
        if (adapter?.isEnabled == true) adapter.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartFailure(errorCode: Int) {
            Log.w(TAG, "Advertising failed: $errorCode")
            main.post {
                if (errorCode == ADVERTISE_FAILED_ALREADY_STARTED) return@post
                advertising = false
                onState(
                    if (errorCode == ADVERTISE_FAILED_FEATURE_UNSUPPORTED) KeyboardState.Unsupported
                    else KeyboardState.NotRegistered
                )
            }
        }
    }

    private val callback = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            main.post {
                if (service.uuid == MARKER) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) { closeServer(); onState(KeyboardState.NotRegistered); return@post }
                val next = pending.removeFirstOrNull()
                if (next != null) { server?.addService(next); return@post }
                servicesReady = true
                if (visible) advertise()
            }
        }

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, state: Int) {
            Log.i(TAG, "Link state $state, bond ${device.bondState}")
            main.post {
                if (state == BluetoothProfile.STATE_CONNECTED && laptop == null) {
                    linked = device
                    reminded = false
                    // Nobody can have connected before the first advert: this link is left over
                    // from a run that ended abruptly
                    if (!advertising && visible && device.bondState == BluetoothDevice.BOND_BONDED) freshLink(device)
                    else remindLater()
                }
                if (state == BluetoothProfile.STATE_DISCONNECTED && device == linked) {
                    linked = null
                    main.removeCallbacks(remind)
                }
                if (state == BluetoothProfile.STATE_DISCONNECTED && device == laptop) {
                    laptop = null
                    if (visible && servicesReady) onState(KeyboardState.Waiting(adapter?.name.orEmpty()))
                }
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicReadRequest(
            device: BluetoothDevice, id: Int, offset: Int, characteristic: BluetoothGattCharacteristic
        ) = reply(device, id, offset, characteristic.value ?: ByteArray(0))

        @Suppress("DEPRECATION")
        override fun onDescriptorReadRequest(
            device: BluetoothDevice, id: Int, offset: Int, descriptor: BluetoothGattDescriptor
        ) = reply(device, id, offset, descriptor.value ?: ByteArray(0))

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice, id: Int, descriptor: BluetoothGattDescriptor,
            prepared: Boolean, response: Boolean, offset: Int, value: ByteArray
        ) {
            if (response) server?.sendResponse(device, id, BluetoothGatt.GATT_SUCCESS, offset, value)
            if (descriptor.uuid != uuid(CLIENT_CONFIG) || descriptor.characteristic.uuid != uuid(REPORT)) return
            val listening = value.isNotEmpty() && value[0].toInt() and 1 == 1
            Log.i(TAG, "Laptop listening: $listening")
            main.post { if (listening) connected(device) else if (device == laptop) laptop = null }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, id: Int, characteristic: BluetoothGattCharacteristic,
            prepared: Boolean, response: Boolean, offset: Int, value: ByteArray
        ) {
            if (response) server?.sendResponse(device, id, BluetoothGatt.GATT_SUCCESS, offset, value)
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            deliveredOk = status == BluetoothGatt.GATT_SUCCESS
            delivered.release()
        }
    }

    private fun connected(device: BluetoothDevice) {
        if (!visible) { dropLink(device); return }
        main.removeCallbacks(remind)
        laptop = device
        freshLinks = 0
        val known = saved.getStringSet(KEY_LAPTOPS, emptySet()).orEmpty()
        if (device.address !in known) saved.edit().putStringSet(KEY_LAPTOPS, known + device.address).apply()
        onState(KeyboardState.Connected(device.label()))
    }

    private fun reply(device: BluetoothDevice, id: Int, offset: Int, value: ByteArray) {
        if (offset > value.size) server?.sendResponse(device, id, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
        else server?.sendResponse(device, id, BluetoothGatt.GATT_SUCCESS, offset, value.copyOfRange(offset, value.size))
    }

    override fun type(text: String, onResult: (SendResult) -> Unit) {
        val target = laptop
        val gatt = server
        val report = input
        if (target == null || gatt == null || report == null) { onResult(SendResult.NotConnected); return }
        val keys = keysFor(text, onResult) ?: return
        onResult(SendResult.Sending)
        worker.execute {
            delivered.drainPermits()
            val ok = keys.all { key ->
                val pressed = send(gatt, target, report, key.modifier, key.code)
                val released = send(gatt, target, report, 0, 0) // always release, even after a failure
                pressed && released
            }
            main.post { onResult(if (ok) SendResult.Sent else SendResult.Failed) }
        }
    }

    @Suppress("DEPRECATION")
    private fun send(
        gatt: BluetoothGattServer, device: BluetoothDevice, report: BluetoothGattCharacteristic, modifier: Int, code: Int
    ): Boolean {
        report.value = bytes(modifier, 0, code, 0, 0, 0, 0, 0)
        val ok = gatt.notifyCharacteristicChanged(device, report, false) &&
            delivered.tryAcquire(2, TimeUnit.SECONDS) && deliveredOk
        Thread.sleep(10)
        return ok
    }

    /** Only leaves the screen: taking the keyboard away here would reach a laptop still linked. */
    override fun stop() = hide()

    @Suppress("DEPRECATION")
    private fun BluetoothGattService.add(id: Int, properties: Int, permissions: Int, value: ByteArray) =
        BluetoothGattCharacteristic(uuid(id), properties, permissions).also {
            it.value = value
            addCharacteristic(it)
        }

    @Suppress("DEPRECATION")
    private fun BluetoothGattCharacteristic.describe(id: Int, permissions: Int, value: ByteArray) =
        addDescriptor(BluetoothGattDescriptor(uuid(id), permissions).also { it.value = value })

    private fun service(id: Int) = BluetoothGattService(uuid(id), BluetoothGattService.SERVICE_TYPE_PRIMARY)

    private fun hidService() = service(HID_SERVICE).apply {
        add(0x2A4A, READ, READ_ENCRYPTED, bytes(0x11, 0x01, 0x00, 0x03)) // HID 1.11, normally connectable
        add(0x2A4B, READ, READ_ENCRYPTED, REPORT_MAP)
        add(0x2A4C, WRITE, WRITE_ENCRYPTED, bytes(0)) // control point
        add(0x2A4E, READ or WRITE, READ_ENCRYPTED or WRITE_ENCRYPTED, bytes(1)) // report protocol
        input = add(REPORT, READ or NOTIFY, READ_ENCRYPTED, ByteArray(8)).apply {
            describe(
                CLIENT_CONFIG,
                BluetoothGattDescriptor.PERMISSION_READ_ENCRYPTED or BluetoothGattDescriptor.PERMISSION_WRITE_ENCRYPTED,
                bytes(0, 0)
            )
            describe(0x2908, BluetoothGattDescriptor.PERMISSION_READ_ENCRYPTED, bytes(1, 1)) // report 1, input
        }
    }

    private fun deviceInfoService() = service(0x180A).apply {
        add(0x2A29, READ, BluetoothGattCharacteristic.PERMISSION_READ, "ScanType".toByteArray())
        add(0x2A50, READ, BluetoothGattCharacteristic.PERMISSION_READ, bytes(2, 0xFF, 0xFF, 1, 0, 1, 0))
    }

    /** One screen's use of the shared keyboard. A screen that was replaced can no longer affect it. */
    private class Session(
        private val keyboard: BleKeyboard, private val onState: (KeyboardState) -> Unit
    ) : LaptopKeyboard by keyboard {
        private fun ifCurrent(action: () -> Unit) { if (keyboard.onState === onState) action() }

        override fun show() {
            keyboard.onState = onState
            keyboard.show()
        }
        override fun hide() = ifCurrent { keyboard.hide() }
        override fun stop() = ifCurrent {
            keyboard.stop()
            keyboard.onState = {}
        }
    }

    companion object {
        @SuppressLint("StaticFieldLeak") // holds the application context only
        private var shared: BleKeyboard? = null

        fun attach(context: Context, onState: (KeyboardState) -> Unit): LaptopKeyboard {
            val keyboard = shared ?: BleKeyboard(context.applicationContext).also { shared = it }
            return Session(keyboard, onState)
        }

        private const val TAG = "BleKeyboard"
        private const val REMIND_AFTER_MS = 3_000L
        private const val MAX_FRESH_LINKS = 3
        private val MARKER: UUID = UUID.fromString("6f0d3c52-8a1e-4b7f-9c35-2d5b1f7e4a90")
        private const val KEY_LAPTOPS = "laptops"
        private const val HID_SERVICE = 0x1812
        private const val REPORT = 0x2A4D
        private const val CLIENT_CONFIG = 0x2902
        private const val READ = BluetoothGattCharacteristic.PROPERTY_READ
        private const val WRITE = BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
        private const val NOTIFY = BluetoothGattCharacteristic.PROPERTY_NOTIFY
        private const val READ_ENCRYPTED = BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED
        private const val WRITE_ENCRYPTED = BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED

        private fun uuid(id: Int): UUID = UUID.fromString("%08x-0000-1000-8000-00805f9b34fb".format(id))
        private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

        // Same keyboard report as HidKeyboard, with report ID 1
        private val REPORT_MAP = bytes(
            0x05,0x01, 0x09,0x06, 0xA1,0x01, 0x85,0x01,
            0x05,0x07, 0x19,0xE0, 0x29,0xE7, 0x15,0x00, 0x25,0x01,
            0x75,0x01, 0x95,0x08, 0x81,0x02,
            0x95,0x01, 0x75,0x08, 0x81,0x01,
            0x95,0x06, 0x75,0x08, 0x15,0x00, 0x25,0x65,
            0x05,0x07, 0x19,0x00, 0x29,0x65, 0x81,0x00,
            0xC0
        )
    }
}
