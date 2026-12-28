package com.example.barcodekb

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Makes the phone appear to the laptop as a standard Bluetooth keyboard. Use from the main thread. */
@SuppressLint("MissingPermission") // permissions are requested in MainActivity
class HidKeyboard(private val context: Context, private val onState: (KeyboardState) -> Unit) : LaptopKeyboard {

    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val worker = Executors.newSingleThreadExecutor()
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private var connectingTo: BluetoothDevice? = null
    private var failedName: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private var bound = false
    private var registered = false
    private var active = false
    private var settling = false
    private var stopped = false
    private var attempts = 0

    // Standard 8-byte keyboard report: modifier, reserved, 6 key codes
    private val descriptor = intArrayOf(
        0x05,0x01, 0x09,0x06, 0xA1,0x01,
        0x05,0x07, 0x19,0xE0, 0x29,0xE7, 0x15,0x00, 0x25,0x01,
        0x75,0x01, 0x95,0x08, 0x81,0x02,
        0x95,0x01, 0x75,0x08, 0x81,0x01,
        0x95,0x06, 0x75,0x08, 0x15,0x00, 0x25,0x65,
        0x05,0x07, 0x19,0x00, 0x29,0x65, 0x81,0x00,
        0xC0
    ).map { it.toByte() }.toByteArray()

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, registered: Boolean) {
            if (stopped) return
            this@HidKeyboard.registered = registered
            if (registered) {
                attempts = 0
                failedName = null
                onState(KeyboardState.Ready())
            } else {
                registrationLost()
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (stopped) return
            when (state) {
                BluetoothProfile.STATE_CONNECTING -> connecting(device)
                BluetoothProfile.STATE_CONNECTED -> {
                    endConnecting()
                    failedName = null
                    host = device
                    onState(KeyboardState.Connected(device.label()))
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    connectingTo?.let { failedName = it.label() }
                    endConnecting()
                    host = null
                    if (registered) onState(KeyboardState.Ready(failedName))
                }
            }
        }
    }

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (stopped) return
            handler.removeCallbacks(noService)
            hid = proxy as BluetoothHidDevice
            attempts = 0
            // Registering while Bluetooth is still starting can crash some phones' Bluetooth
            scheduleRegister(if (settling) SETTLE_MS else 0)
        }

        override fun onServiceDisconnected(profile: Int) {
            if (stopped) return
            hid = null
            bluetoothLost()
        }
    }

    private val bluetoothSwitch = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> bluetoothLost()
                BluetoothAdapter.STATE_ON -> if (!registered) {
                    onState(KeyboardState.Starting)
                    if (!bound) bind()
                    if (hid == null) waitForService() else scheduleRegister(SETTLE_MS)
                }
            }
        }
    }

    /** Bluetooth is on but its keyboard service never answered: the phone maker left it out. */
    private val noService = Runnable { onState(KeyboardState.Unsupported) }
    private val registerNow = Runnable { tryRegister() }
    private val connectTimeout = Runnable {
        val device = connectingTo ?: return@Runnable
        endConnecting()
        failedName = device.label()
        hid?.disconnect(device) // give up on the stuck attempt
        onState(KeyboardState.Ready(failedName))
    }

    override fun start() {
        if (adapter == null) { onState(KeyboardState.Unsupported); return }
        context.registerReceiver(bluetoothSwitch, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        bind()
        if (adapter.isEnabled) waitForService() else bluetoothLost()
    }

    private fun bind() {
        bound = adapter?.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE) == true
    }

    private fun waitForService() {
        handler.removeCallbacks(noService)
        handler.postDelayed(noService, SERVICE_TIMEOUT_MS)
    }

    /**
     * Android unregisters the keyboard whenever the app leaves the foreground, so this
     * must be called each time the app returns. Does nothing if already registered.
     */
    override fun resume() {
        active = true
        attempts = 0
        if (!registered && hid != null) scheduleRegister(if (settling) SETTLE_MS else 0)
    }

    override fun pause() {
        active = false
        handler.removeCallbacks(registerNow)
    }

    override fun retry() {
        attempts = 0
        onState(KeyboardState.Starting)
        scheduleRegister(0)
    }

    private fun scheduleRegister(delay: Long) {
        handler.removeCallbacks(registerNow)
        if (active) handler.postDelayed(registerNow, delay)
    }

    private fun tryRegister() {
        val keyboard = hid
        if (registered) return
        if (keyboard == null) { registrationLost(); return }
        settling = false
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "ScanType", "Barcode scanner", "ScanType",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD, descriptor
        )
        if (!keyboard.registerApp(sdp, null, null, context.mainExecutor, callback)) registrationLost()
    }

    /** Retries a few times before telling the user, but only while the app is on screen. */
    private fun registrationLost() {
        host = null
        endConnecting()
        when {
            adapter?.isEnabled != true -> onState(KeyboardState.BluetoothOff)
            !active -> onState(KeyboardState.Starting) // resume() registers again
            attempts < MAX_RETRIES -> {
                attempts++
                onState(KeyboardState.Starting)
                scheduleRegister(RETRY_MS * attempts)
            }
            else -> onState(KeyboardState.NotRegistered)
        }
    }

    private fun bluetoothLost() {
        settling = true
        registered = false
        host = null
        endConnecting()
        handler.removeCallbacks(registerNow)
        handler.removeCallbacks(noService)
        if (adapter?.isEnabled == true) {
            onState(KeyboardState.Starting)
            waitForService()
        } else {
            onState(KeyboardState.BluetoothOff)
        }
    }

    override fun pairedDevices(): List<BluetoothDevice> = adapter?.bondedDevices.orEmpty().toList()

    override fun connect(device: BluetoothDevice) {
        failedName = null
        connecting(device)
        if (hid?.connect(device) != true) {
            endConnecting()
            failedName = device.label()
            onState(KeyboardState.Ready(failedName))
        }
    }

    private fun connecting(device: BluetoothDevice) {
        if (connectingTo == null) handler.postDelayed(connectTimeout, CONNECT_TIMEOUT_MS)
        connectingTo = device
        onState(KeyboardState.Connecting(device.label()))
    }

    private fun endConnecting() {
        handler.removeCallbacks(connectTimeout)
        connectingTo = null
    }

    override fun type(text: String, onResult: (SendResult) -> Unit) {
        val target = host
        val keyboard = hid
        if (target == null || keyboard == null) { onResult(SendResult.NotConnected); return }
        val keys = keysFor(text, onResult) ?: return
        onResult(SendResult.Sending)
        worker.execute {
            val ok = keys.all { key ->
                val down = ByteArray(8).also {
                    it[0] = key.modifier.toByte()
                    it[2] = key.code.toByte()
                }
                val pressed = keyboard.sendReport(target, 0, down)
                Thread.sleep(8)
                val released = keyboard.sendReport(target, 0, ByteArray(8))
                Thread.sleep(8)
                pressed && released
            }
            context.mainExecutor.execute { onResult(if (ok) SendResult.Sent else SendResult.Failed) }
        }
    }

    override fun stop() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        if (adapter != null) context.unregisterReceiver(bluetoothSwitch)
        hid?.unregisterApp()
        hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        worker.shutdown()
    }

    companion object {
        /** True if this phone's maker removed the Bluetooth keyboard service. Only valid with Bluetooth on. */
        fun isMissing(context: Context): Boolean =
            Build.VERSION.SDK_INT < 33 &&
                context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true &&
                context.packageManager.queryIntentServices(
                    Intent("android.bluetooth.IBluetoothHidDevice"), 0
                ).isEmpty()

        private const val SETTLE_MS = 2_000L
        private const val RETRY_MS = 1_500L
        private const val MAX_RETRIES = 3
        private const val SERVICE_TIMEOUT_MS = 10_000L
        private const val CONNECT_TIMEOUT_MS = 20_000L
    }
}

@SuppressLint("MissingPermission")
fun BluetoothDevice.label(): String = name ?: address
