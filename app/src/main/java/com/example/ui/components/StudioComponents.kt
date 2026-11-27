package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.audio.AudioRouteState
import com.example.audio.OutputRouteCategory
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SpotlightAmber
import com.example.ui.theme.TallyCrimson
import java.io.File
import kotlin.math.max

fun formatDurationMs(ms: Long): String {
    val safe = max(0L, ms)
    val totalSec = safe / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}

fun formatTimecodeMs(ms: Long): String {
    val safe = max(0L, ms)
    val mins = safe / 60_000L
    val secs = (safe % 60_000L) / 1000L
    val tenths = (safe % 1000L) / 100L
    return "%02d:%02d.%d".format(mins, secs, tenths)
}

fun shareExportedPerformance(
    context: Context,
    localFilePath: String,
    mediaStoreUriString: String,
    isVideo: Boolean,
    title: String
) {
    val mime = if (isVideo) "video/mp4" else "audio/mp4"
    val shareUri: Uri? = when {
        mediaStoreUriString.isNotBlank() -> runCatching { Uri.parse(mediaStoreUriString) }.getOrNull()
        localFilePath.isNotBlank() && File(localFilePath).exists() -> {
            runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    File(localFilePath)
                )
            }.getOrNull()
        }
        else -> null
    }

    if (shareUri == null) return
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, shareUri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(sendIntent, "Share Performance")
    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}

@Composable
fun AudioRouteBanner(
    routeState: AudioRouteState,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val (bgColor, accentColor, icon) = when (routeState.outputCategory) {
        OutputRouteCategory.WIRED_HEADPHONES -> Triple(
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            SignalEmerald,
            Icons.Default.Headphones
        )
        OutputRouteCategory.USB_AUDIO -> Triple(
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            SignalEmerald,
            Icons.Default.Usb
        )
        OutputRouteCategory.BLUETOOTH -> Triple(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            SpotlightAmber,
            Icons.Default.BluetoothAudio
        )
        OutputRouteCategory.BUILTIN_SPEAKER -> Triple(
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
            TallyCrimson,
            Icons.Default.VolumeUp
        )
    }

    val clickableMod = if (onClick != null) modifier.clickable(onClick = onClick) else modifier

    Row(
        modifier = clickableMod
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = routeState.outputLabel,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
            Text(
                text = routeState.outputLabel,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Mic: ${routeState.selectedInput?.label ?: "Default"} • Est. ${routeState.estimatedRouteLatencyMs} ms",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun StudioVuMeter(
    levelNormalized: Float,
    dbFs: Float,
    isClipping: Boolean,
    modifier: Modifier = Modifier,
    segments: Int = 24
) {
    val activeSegments = (levelNormalized.coerceIn(0f, 1f) * segments).toInt()
    val inactiveColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
        ) {
            val gap = 3.dp.toPx()
            val segWidth = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(2f)
            for (i in 0 until segments) {
                val frac = i.toFloat() / segments
                val segColor = when {
                    i >= activeSegments -> inactiveColor
                    frac > 0.84f -> TallyCrimson
                    frac > 0.62f -> SpotlightAmber
                    else -> SignalEmerald
                }
                drawRoundRect(
                    color = segColor,
                    topLeft = Offset(i * (segWidth + gap), 0f),
                    size = Size(segWidth, size.height),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
            }
        }
        Text(
            text = if (isClipping) "CLIP!" else "${dbFs.toInt()} dB",
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
            color = if (isClipping) TallyCrimson else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun WaveformBarVisualizer(
    peaks: List<Float>,
    progressFraction: Float,
    modifier: Modifier = Modifier,
    activeColor: Color = SpotlightAmber,
    inactiveColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
) {
    val safePeaks = peaks.ifEmpty { List(48) { 0.25f } }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        val count = safePeaks.size
        val gap = 2.5.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
        val centerY = size.height / 2f

        for (i in 0 until count) {
            val barFrac = i.toFloat() / count.coerceAtLeast(1)
            val amp = safePeaks[i].coerceIn(0.08f, 1f)
            val barHeight = amp * size.height * 0.92f
            val color = if (barFrac <= progressFraction) activeColor else inactiveColor
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barWidth + gap), centerY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
