package com.example.barcodekb

import android.bluetooth.BluetoothDevice

sealed interface KeyboardState {
    data object Starting : KeyboardState
    data object Unsupported : KeyboardState
    data object BluetoothOff : KeyboardState
    data object NotRegistered : KeyboardState
    /** The phone can connect to a laptop. [failedName] is set when the last attempt failed. */
    data class Ready(val failedName: String? = null) : KeyboardState
    /** Only the laptop can connect. It lists this phone as [phoneName]. */
    data class Waiting(val phoneName: String) : KeyboardState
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

/** A way for the phone to act as the laptop's keyboard. Use from the main thread. */
interface LaptopKeyboard {
    fun start()
    fun stop()

    /** The app came to, or left, the screen. */
    fun show() {}
    fun hide() {}

    /** The app gained, or lost, focus. */
    fun resume() {}
    fun pause() {}

    fun retry() {}
    fun pairedDevices(): List<BluetoothDevice> = emptyList()
    fun connect(device: BluetoothDevice) {}

    /**
     * Types the text followed by Enter. If any character can't be typed, nothing is sent.
     * [onResult] is always called on the main thread.
     */
    fun type(text: String, onResult: (SendResult) -> Unit)
}

/** Key presses for the text plus Enter, or null after reporting a character that can't be typed. */
internal fun keysFor(text: String, onResult: (SendResult) -> Unit): List<KeyPress>? =
    (text + "\n").map { c ->
        KeyMap.keyFor(c) ?: run { onResult(SendResult.Untypeable(c)); return null }
    }
