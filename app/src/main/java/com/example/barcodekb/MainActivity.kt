package com.example.barcodekb

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage

@SuppressLint("MissingPermission")
class MainActivity : ComponentActivity() {

    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var preview: PreviewView
    private var keyboard: HidKeyboard? = null
    private val scanner = BarcodeScanning.getClient()
    private var lastCode = ""
    private var lastSeen = 0L

    private val permissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it }) begin()
        else status.text = "Camera and Bluetooth permissions are required"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 16f }
        result = TextView(this).apply { textSize = 20f }
        preview = PreviewView(this)

        val discover = Button(this).apply {
            text = "Make phone discoverable"
            setOnClickListener {
                startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE))
            }
        }
        val connect = Button(this).apply {
            text = "Connect to paired laptop"
            setOnClickListener { chooseDevice() }
        }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(32, 32, 32, 32)
            addView(status)
            addView(discover)
            addView(connect)
            addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(result)
        })

        val needed = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 31) {
            needed += Manifest.permission.BLUETOOTH_CONNECT
            needed += Manifest.permission.BLUETOOTH_ADVERTISE
        }
        permissions.launch(needed.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        keyboard?.register()
    }

    private fun begin() {
        keyboard = HidKeyboard(this) { msg -> runOnUiThread { status.text = msg } }
            .also { it.start() }
        startCamera()
    }

    private fun chooseDevice() {
        val kb = keyboard ?: return
        val devices = kb.pairedDevices()
        AlertDialog.Builder(this)
            .setTitle("Paired devices")
            .setItems(devices.map { it.name ?: it.address }.toTypedArray()) { _, i ->
                kb.connect(devices[i])
            }
            .show()
    }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun startCamera() {
        val camera = LifecycleCameraController(this)
        camera.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        camera.imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        camera.setImageAnalysisAnalyzer(mainExecutor) { frame ->
            val image = frame.image
            if (image == null) { frame.close(); return@setImageAnalysisAnalyzer }
            scanner.process(InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees))
                .addOnSuccessListener { codes ->
                    codes.firstOrNull()?.rawValue?.let { onCode(it) }
                }
                .addOnCompleteListener { frame.close() }
        }
        camera.bindToLifecycle(this)
        preview.controller = camera
    }

    /** Send each code once; it must leave the view for 2 s before it repeats. */
    private fun onCode(code: String) {
        val now = SystemClock.elapsedRealtime()
        val repeat = code == lastCode && now - lastSeen < 2000
        lastSeen = now
        if (repeat) return
        if (keyboard?.type(code) == true) {
            lastCode = code
            result.text = "Sent: $code"
        } else {
            result.text = "Not connected: $code"
        }
    }

    override fun onDestroy() {
        keyboard?.stop()
        scanner.close()
        super.onDestroy()
    }
}
