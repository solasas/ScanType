package com.example.barcodekb

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import java.util.concurrent.Executors

/** Makes the phone appear to the laptop as a standard Bluetooth keyboard. */
@SuppressLint("MissingPermission") // permissions are requested in MainActivity
class HidKeyboard(private val context: Context, private val onStatus: (String) -> Unit) {

    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private val worker = Executors.newSingleThreadExecutor()
    private var hid: BluetoothHidDevice? = null
    @Volatile private var host: BluetoothDevice? = null
    private var registered = false // main thread only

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
            if (!registered) {
                host = null
                onStatus("Keyboard not registered")
                return
            }
            onStatus("Ready. Pair from the laptop, or tap Connect")
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device
                onStatus("Connected to ${device.name}")
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                host = null
                onStatus("Disconnected")
            }
        }
    }

    fun start() {
        adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                hid = proxy as BluetoothHidDevice
                register()
            }
            override fun onServiceDisconnected(profile: Int) {
                hid = null
                host = null
                registered = false
            }
        }, BluetoothProfile.HID_DEVICE)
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
        if (!keyboard.registerApp(sdp, null, null, context.mainExecutor, callback)) {
            onStatus("Keyboard not registered")
        }
    }

    fun pairedDevices(): List<BluetoothDevice> = adapter.bondedDevices.toList()

    fun connect(device: BluetoothDevice) { hid?.connect(device) }

    /** Types the text followed by Enter. Returns false if no laptop is connected. */
    fun type(text: String): Boolean {
        val target = host ?: return false
        val keyboard = hid ?: return false
        worker.execute {
            for (c in text + "\n") {
                val (mod, key) = keyFor(c) ?: continue
                val down = ByteArray(8).also { it[0] = mod.toByte(); it[2] = key.toByte() }
                keyboard.sendReport(target, 0, down)
                Thread.sleep(8)
                keyboard.sendReport(target, 0, ByteArray(8)) // release
                Thread.sleep(8)
            }
        }
        return true
    }

    /** US keyboard layout: character -> (modifier, HID key code). */
    private fun keyFor(c: Char): Pair<Int, Int>? {
        val shift = 0x02
        return when (c) {
            in 'a'..'z' -> 0 to 4 + (c - 'a')
            in 'A'..'Z' -> shift to 4 + (c - 'A')
            in '1'..'9' -> 0 to 30 + (c - '1')
            '0' -> 0 to 39
            '\n' -> 0 to 40
            '\t' -> 0 to 43
            ' ' -> 0 to 44
            else -> {
                val plain = "-=[]\\"
                val shifted = "_+{}|"
                val codes = intArrayOf(45, 46, 47, 48, 49)
                val plain2 = ";'`,./"
                val shifted2 = ":\"~<>?"
                val digitSymbols = "!@#$%^&*()"
                when {
                    c in plain -> 0 to codes[plain.indexOf(c)]
                    c in shifted -> shift to codes[shifted.indexOf(c)]
                    c in plain2 -> 0 to 51 + plain2.indexOf(c)
                    c in shifted2 -> shift to 51 + shifted2.indexOf(c)
                    c in digitSymbols -> shift to 30 + digitSymbols.indexOf(c)
                    else -> null
                }
            }
        }
    }

    fun stop() {
        hid?.unregisterApp()
        hid?.let { adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        worker.shutdown()
    }
}
