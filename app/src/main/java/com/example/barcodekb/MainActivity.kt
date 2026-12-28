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
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import com.example.barcodekb.ui.AppTheme
import com.example.barcodekb.ui.DeviceDialog
import com.example.barcodekb.ui.PermissionScreen
import com.example.barcodekb.ui.ScannerScreen
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

data class Scan(val code: String, val result: SendResult)

@SuppressLint("MissingPermission")
class MainActivity : ComponentActivity() {

    private var keyboard: LaptopKeyboard? = null
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(
            Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
            Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39, Barcode.FORMAT_ITF,
            Barcode.FORMAT_QR_CODE, Barcode.FORMAT_DATA_MATRIX
        ).build()
    )
    private val filter = ScanFilter()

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
                        onRetry = { keyboard?.retry() }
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
        keyboard?.resume()
    }

    override fun onPause() {
        keyboard?.pause()
        super.onPause()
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
        if (HidKeyboard.isMissing(this)) useBle()
        else {
            val hid = HidKeyboard(this) { if (it == KeyboardState.Unsupported) useBle() else state = it }
            keyboard = hid // before start(), which may switch to Low Energy straight away
            hid.start()
        }
        startCamera()
    }

    /** For phones without the normal Bluetooth keyboard service. */
    private fun useBle() {
        keyboard?.stop()
        keyboard = BleKeyboard.attach(this) { state = it }.also {
            it.start()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) it.show()
        }
    }

    override fun onStart() {
        super.onStart()
        keyboard?.show()
    }

    override fun onStop() {
        keyboard?.hide()
        super.onStop()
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
        // The default is 640x480, too coarse for small barcodes
        controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
            )
            .build()
        controller.setImageAnalysisAnalyzer(mainExecutor) { frame ->
            val image = frame.image
            if (image == null) { frame.close(); return@setImageAnalysisAnalyzer }
            scanner.process(InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees))
                .addOnSuccessListener { codes ->
                    // The code nearest the middle is the one being aimed at
                    val turned = frame.imageInfo.rotationDegrees % 180 != 0
                    val midX = (if (turned) frame.height else frame.width) / 2
                    val midY = (if (turned) frame.width else frame.height) / 2
                    codes.filter { it.rawValue != null }.minByOrNull { code ->
                        val box = code.boundingBox ?: return@minByOrNull Int.MAX_VALUE
                        val dx = box.centerX() - midX
                        val dy = box.centerY() - midY
                        dx * dx + dy * dy
                    }?.let { onCode(it) }
                }
                .addOnCompleteListener { frame.close() }
        }
        controller.bindToLifecycle(this)
        camera = controller
    }

    private fun onCode(barcode: Barcode) {
        val code = barcode.rawValue ?: return
        // These formats often have no check digit, so a misread can look valid
        val weak = barcode.format == Barcode.FORMAT_ITF || barcode.format == Barcode.FORMAT_CODE_39
        if (!filter.accept(code, if (weak) 4 else 2, SystemClock.elapsedRealtime())) return
        keyboard?.type(code) { lastScan = Scan(code, it) }
    }

    override fun onDestroy() {
        keyboard?.stop()
        scanner.close()
        super.onDestroy()
    }
}
