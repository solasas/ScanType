package com.example.barcodekb

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import java.util.concurrent.Executors

sealed interface KeyboardState {
    data object Starting : KeyboardState
    data object Unsupported : KeyboardState
    data object BluetoothOff : KeyboardState
    data object NotRegistered : KeyboardState
    /** [failedName] is set when the last connection attempt failed. */
    data class Ready(val failedName: String? = null) : KeyboardState
    data class Connecting(val name: String) : KeyboardState
    data class Connected(val name: String) : KeyboardState
}

sealed interface SendResult {
    data object Sending : SendResult
    data object Sent : SendResult
    data object NotConnected : SendResult
    data class Untypeable(val char: Char) : SendResult
    data object Failed : SendResult
}

/** Makes the phone appear to the laptop as a standard Bluetooth keyboard. Use from the main thread. */
@SuppressLint("MissingPermission") // permissions are requested in MainActivity
class HidKeyboard(private val context: Context, private val onState: (KeyboardState) -> Unit) {

    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val worker = Executors.newSingleThreadExecutor()
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private var connectingName: String? = null
    private var registered = false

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
            this@HidKeyboard.registered = registered
            if (registered) onState(KeyboardState.Ready()) else lost()
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTING -> {
                    connectingName = device.label()
                    onState(KeyboardState.Connecting(device.label()))
                }
                BluetoothProfile.STATE_CONNECTED -> {
                    host = device
                    connectingName = null
                    onState(KeyboardState.Connected(device.label()))
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    val failed = connectingName
                    host = null
                    connectingName = null
                    if (registered) onState(KeyboardState.Ready(failed)) else lost()
                }
            }
        }
    }

    fun start() {
        val bound = adapter?.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                hid = proxy as BluetoothHidDevice
                register()
            }
            override fun onServiceDisconnected(profile: Int) {
                hid = null
                registered = false
                lost()
            }
        }, BluetoothProfile.HID_DEVICE) ?: false
        when {
            adapter == null -> onState(KeyboardState.Unsupported)
            !adapter.isEnabled -> onState(KeyboardState.BluetoothOff)
            !bound -> onState(KeyboardState.Unsupported)
        }
    }

    /**
     * Android unregisters the keyboard whenever the app leaves the foreground, so this
     * must be called each time the app returns. Does nothing if already registered.
     */
    fun register() {
        val keyboard = hid ?: return
        if (registered) return
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Barcode Keyboard", "Barcode scanner", "Example",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD, descriptor
        )
        if (!keyboard.registerApp(sdp, null, null, context.mainExecutor, callback)) lost()
    }

    private fun lost() {
        host = null
        connectingName = null
        onState(
            if (adapter?.isEnabled == true) KeyboardState.NotRegistered
            else KeyboardState.BluetoothOff
        )
    }

    fun pairedDevices(): List<BluetoothDevice> = adapter?.bondedDevices.orEmpty().toList()

    fun connect(device: BluetoothDevice) {
        val name = device.label()
        connectingName = name
        onState(KeyboardState.Connecting(name))
        if (hid?.connect(device) != true) {
            connectingName = null
            onState(KeyboardState.Ready(name))
        }
    }

    /**
     * Types the text followed by Enter. If any character can't be typed, nothing is sent.
     * [onResult] is always called on the main thread.
     */
    fun type(text: String, onResult: (SendResult) -> Unit) {
        val target = host
        val keyboard = hid
        if (target == null || keyboard == null) { onResult(SendResult.NotConnected); return }
        val keys = (text + "\n").map { c ->
            KeyMap.keyFor(c) ?: run { onResult(SendResult.Untypeable(c)); return }
        }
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

    fun stop() {
        hid?.unregisterApp()
        hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        worker.shutdown()
    }
}

@SuppressLint("MissingPermission")
fun BluetoothDevice.label(): String = name ?: address
