package com.example.barcodekb

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.barcodekb.ui.AppTheme
import com.example.barcodekb.ui.DeviceDialog
import com.example.barcodekb.ui.PermissionScreen
import com.example.barcodekb.ui.ScannerScreen
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage

data class Scan(val code: String, val result: SendResult)

@SuppressLint("MissingPermission")
class MainActivity : ComponentActivity() {

    private var keyboard: HidKeyboard? = null
    private val scanner = BarcodeScanning.getClient()
    private var lastCode = ""
    private var lastSeen = 0L

    private var allowed by mutableStateOf(false)
    private var askInSettings by mutableStateOf(false)
    private var state by mutableStateOf<KeyboardState>(KeyboardState.Starting)
    private var lastScan by mutableStateOf<Scan?>(null)
    private var devices by mutableStateOf<List<BluetoothDevice>?>(null)
    private var camera by mutableStateOf<LifecycleCameraController?>(null)

    private val needed = buildList {
        add(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 31) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
        }
    }

    private val permissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (missing().isEmpty()) begin()
        else askInSettings = missing().none { shouldShowRequestPermissionRationale(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (missing().isEmpty()) begin()
        setContent {
            AppTheme {
                if (!allowed) {
                    PermissionScreen(askInSettings, ::requestAccess)
                } else {
                    ScannerScreen(
                        state = state,
                        lastScan = lastScan,
                        camera = camera,
                        onPair = { startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)) },
                        onConnect = ::chooseDevice,
                        onTurnOn = { startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                        onRetry = { keyboard?.register() }
                    )
                    devices?.let { list ->
                        DeviceDialog(
                            names = list.map { it.label() },
                            onPick = { devices = null; keyboard?.connect(list[it]) },
                            onDismiss = { devices = null }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Covers access granted from the system settings screen
        if (!allowed && missing().isEmpty()) begin()
        keyboard?.register()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge() // match system bar icons to the new light or dark theme
    }

    private fun missing() =
        needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    private fun requestAccess() {
        if (askInSettings) {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            )
        } else {
            permissions.launch(missing().toTypedArray())
        }
    }

    private fun begin() {
        if (allowed) return
        allowed = true
        keyboard = HidKeyboard(this) { state = it }.also { it.start() }
        startCamera()
    }

    /** Computers first, since earbuds and watches are listed too. */
    private fun chooseDevice() {
        devices = keyboard?.pairedDevices().orEmpty().sortedBy {
            it.bluetoothClass?.majorDeviceClass != BluetoothClass.Device.Major.COMPUTER
        }
    }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun startCamera() {
        val controller = LifecycleCameraController(this)
        controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        controller.imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        controller.setImageAnalysisAnalyzer(mainExecutor) { frame ->
            val image = frame.image
            if (image == null) { frame.close(); return@setImageAnalysisAnalyzer }
            scanner.process(InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees))
                .addOnSuccessListener { codes ->
                    codes.firstOrNull()?.rawValue?.let { onCode(it) }
                }
                .addOnCompleteListener { frame.close() }
        }
        controller.bindToLifecycle(this)
        camera = controller
    }

    /** Handle each code once; it must leave the view for 2 s before it repeats. */
    private fun onCode(code: String) {
        val now = SystemClock.elapsedRealtime()
        val repeat = code == lastCode && now - lastSeen < 2000
        lastSeen = now
        if (repeat) return
        lastCode = code
        keyboard?.type(code) { lastScan = Scan(code, it) }
    }

    override fun onDestroy() {
        keyboard?.stop()
        scanner.close()
        super.onDestroy()
    }
}
