package com.example.barcodekb.ui

import androidx.annotation.DrawableRes
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.barcodekb.KeyboardState
import com.example.barcodekb.R
import com.example.barcodekb.Scan
import com.example.barcodekb.SendResult

private enum class Tone { Neutral, Success, Error }

@Composable
fun ScannerScreen(
    state: KeyboardState,
    lastScan: Scan?,
    camera: LifecycleCameraController?,
    onPair: () -> Unit,
    onConnect: () -> Unit,
    onTurnOn: () -> Unit,
    onRetry: () -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.app_name),
                Modifier.padding(horizontal = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            StatusCard(state, onPair, onConnect, onTurnOn, onRetry)
            CameraCard(camera, Modifier.weight(1f).fillMaxWidth())
            ResultCard(lastScan)
        }
    }
}

@Composable
private fun StatusCard(
    state: KeyboardState,
    onPair: () -> Unit,
    onConnect: () -> Unit,
    onTurnOn: () -> Unit,
    onRetry: () -> Unit
) {
    val title: String
    val detail: String
    var tone = Tone.Neutral
    var icon = R.drawable.ic_bluetooth
    when (state) {
        KeyboardState.Starting -> {
            title = stringResource(R.string.status_starting)
            detail = stringResource(R.string.status_starting_detail)
        }
        KeyboardState.Unsupported -> {
            title = stringResource(R.string.status_unsupported)
            detail = stringResource(R.string.status_unsupported_detail)
            tone = Tone.Error; icon = R.drawable.ic_error
        }
        KeyboardState.BluetoothOff -> {
            title = stringResource(R.string.status_bluetooth_off)
            detail = stringResource(R.string.status_bluetooth_off_detail)
            tone = Tone.Error
        }
        KeyboardState.NotRegistered -> {
            title = stringResource(R.string.status_not_registered)
            detail = stringResource(R.string.status_not_registered_detail)
            tone = Tone.Error; icon = R.drawable.ic_error
        }
        is KeyboardState.Ready -> {
            title = stringResource(R.string.status_ready)
            detail = state.failedName?.let { stringResource(R.string.status_connect_failed, it) }
                ?: stringResource(R.string.status_ready_detail)
            if (state.failedName != null) { tone = Tone.Error; icon = R.drawable.ic_error }
        }
        is KeyboardState.Waiting -> {
            title = stringResource(R.string.status_ready)
            detail = stringResource(R.string.status_waiting_detail, state.phoneName)
        }
        is KeyboardState.Connecting -> {
            title = stringResource(R.string.status_connecting)
            detail = state.name
            icon = R.drawable.ic_laptop
        }
        is KeyboardState.Connected -> {
            title = stringResource(R.string.status_connected)
            detail = state.name
            tone = Tone.Success; icon = R.drawable.ic_laptop
        }
    }
    val busy = state is KeyboardState.Connecting || state == KeyboardState.Starting

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToneIcon(icon, tone, busy)
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            when (state) {
                is KeyboardState.Ready -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onPair, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_pair))
                    }
                    Button(onConnect, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_connect))
                    }
                }
                KeyboardState.BluetoothOff -> WideButton(R.string.action_turn_on, onTurnOn)
                KeyboardState.NotRegistered -> WideButton(R.string.action_retry, onRetry)
                else -> Unit
            }
        }
    }
}

@Composable
private fun CameraCard(camera: LifecycleCameraController?, modifier: Modifier) {
    val description = stringResource(R.string.camera_description)
    Box(modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black)) {
        if (camera != null) {
            AndroidView(
                factory = { context ->
                    PreviewView(context).apply {
                        // TextureView, so the rounded corners clip correctly
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }
                },
                update = { it.controller = camera },
                modifier = Modifier.fillMaxSize().semantics { contentDescription = description }
            )
        }
        ScanFrame(Modifier.align(Alignment.Center).fillMaxSize())
        Text(
            stringResource(R.string.camera_hint),
            Modifier.align(Alignment.BottomCenter).padding(16.dp)
                .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

/** Four corner brackets. Only a guide: codes anywhere in the picture are read. */
@Composable
private fun ScanFrame(modifier: Modifier) {
    Canvas(modifier) {
        val frame = Size(size.width * 0.76f, minOf(size.width * 0.5f, size.height * 0.55f))
        val origin = Offset((size.width - frame.width) / 2, (size.height - frame.height) / 2)
        val arm = minOf(32.dp.toPx(), frame.height / 3)
        val edge = 4.dp.toPx()
        for (left in listOf(true, false)) for (top in listOf(true, false)) {
            val x = if (left) origin.x - edge else origin.x + frame.width - arm
            val y = if (top) origin.y - edge else origin.y + frame.height - arm
            clipRect(x, y, x + arm + edge, y + arm + edge) {
                drawRoundRect(
                    Color.White, origin, frame,
                    CornerRadius(18.dp.toPx()), Stroke(edge)
                )
            }
        }
    }
}

@Composable
private fun ResultCard(scan: Scan?) {
    Card {
        Row(
            Modifier.padding(16.dp).fillMaxWidth()
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (scan == null) {
                ToneIcon(R.drawable.ic_barcode, Tone.Neutral)
                Text(
                    stringResource(R.string.result_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Row
            }
            val message = when (val r = scan.result) {
                SendResult.Sending -> stringResource(R.string.result_sending)
                SendResult.Sent -> stringResource(R.string.result_sent)
                SendResult.NotConnected -> stringResource(R.string.result_not_connected)
                SendResult.Failed -> stringResource(R.string.result_failed)
                is SendResult.Untypeable -> stringResource(R.string.result_untypeable, r.char.readable())
            }
            when (scan.result) {
                SendResult.Sending -> ToneIcon(R.drawable.ic_barcode, Tone.Neutral, busy = true)
                SendResult.Sent -> ToneIcon(R.drawable.ic_check, Tone.Success)
                else -> ToneIcon(R.drawable.ic_error, Tone.Error)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    scan.code,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (scan.result) {
                        SendResult.Sending -> MaterialTheme.colorScheme.onSurfaceVariant
                        SendResult.Sent -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.error
                    }
                )
            }
        }
    }
}

/** Control characters are invisible, so show their code instead. */
private fun Char.readable(): String =
    if (isISOControl() || isWhitespace() || isSurrogate()) "U+%04X".format(code) else "“$this”"

@Composable
fun DeviceDialog(names: List<String>, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.devices_title)) },
        text = {
            if (names.isEmpty()) Text(stringResource(R.string.devices_empty))
            else LazyColumn {
                itemsIndexed(names) { i, name ->
                    Text(
                        name,
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable { onPick(i) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
fun PermissionScreen(askInSettings: Boolean, onAllow: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ToneIcon(R.drawable.ic_barcode, Tone.Neutral)
            Text(
                stringResource(R.string.permission_title),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Text(
                stringResource(R.string.permission_detail),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (askInSettings) Text(
                stringResource(R.string.permission_settings_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
            WideButton(
                if (askInSettings) R.string.permission_settings else R.string.permission_allow, onAllow
            )
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 1.dp,
        content = content
    )
}

@Composable
private fun WideButton(label: Int, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(label)) }
}

/** Decorative: the text beside it always carries the meaning. */
@Composable
private fun ToneIcon(@DrawableRes icon: Int, tone: Tone, busy: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        Tone.Neutral -> colors.primaryContainer to colors.onPrimaryContainer
        Tone.Success -> colors.tertiaryContainer to colors.onTertiaryContainer
        Tone.Error -> colors.errorContainer to colors.onErrorContainer
    }
    Box(Modifier.size(48.dp).background(container, CircleShape), contentAlignment = Alignment.Center) {
        if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = content, strokeWidth = 3.dp)
        else Icon(painterResource(icon), contentDescription = null, tint = content)
    }
}
