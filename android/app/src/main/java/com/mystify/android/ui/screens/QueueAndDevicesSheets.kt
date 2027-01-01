package com.mystify.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mystify.android.R
import com.mystify.android.domain.model.Device
import com.mystify.android.domain.model.QueueState
import com.mystify.android.domain.model.Track
import com.mystify.android.ui.components.LoadingState
import com.mystify.android.ui.components.TrackRow
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifySpacing

@Composable
fun QueueScreen(
    queueState: QueueState,
    isPlaying: Boolean,
    isLoading: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPlayTrack: (Track) -> Unit
) {
    val colors = LocalMystifyColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = colors.textPrimary)
            }
            Text(
                text = "Queue",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh queue", tint = colors.textPrimary)
            }
        }

        if (isLoading && queueState.queue.isEmpty() && queueState.currentlyPlaying == null) {
            LoadingState()
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = MystifySpacing.BottomPlayerClearance, top = 8.dp)
            ) {
                queueState.currentlyPlaying?.let { current ->
                    item("h_now") {
                        Text(
                            text = "Now playing",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = MystifySpacing.ScreenPadding, vertical = 6.dp)
                        )
                    }
                    item("now") {
                        TrackRow(
                            track = current,
                            isCurrent = true,
                            isPlaying = isPlaying,
                            onClick = {},
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
                item("h_next") {
                    Text(
                        text = "Next up",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(start = MystifySpacing.ScreenPadding, end = MystifySpacing.ScreenPadding, top = 16.dp, bottom = 6.dp)
                    )
                }
                if (queueState.queue.isEmpty()) {
                    item("empty") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = "Your queue is empty.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textSecondary
                            )
                        }
                    }
                } else {
                    itemsIndexed(queueState.queue, key = { idx, t -> "${idx}_${t.id}" }) { _, track ->
                        TrackRow(
                            track = track,
                            isCurrent = false,
                            isPlaying = false,
                            onClick = { onPlayTrack(track) },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DevicesScreen(
    devices: List<Device>,
    isLocalActive: Boolean,
    volumePercent: Int?,
    isLoading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectDevice: (Device) -> Unit,
    onSelectLocalPhone: () -> Unit,
    onVolumeChange: (Int) -> Unit
) {
    val colors = LocalMystifyColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = colors.textPrimary)
            }
            Text(
                text = "Connect to a device",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh devices", tint = colors.textPrimary)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = MystifySpacing.ScreenPadding,
                end = MystifySpacing.ScreenPadding,
                top = 12.dp,
                bottom = MystifySpacing.BottomPlayerClearance
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item("local_device") {
                DeviceCard(
                    title = "This phone (Local Audio)",
                    subtitle = "Plays MP3, FLAC, OGG, WAV, and M4A files from device storage",
                    icon = Icons.Filled.Smartphone,
                    isActive = isLocalActive,
                    onClick = onSelectLocalPhone
                )
            }

            item("h_spotify") {
                Text(
                    text = "Spotify Connect devices",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                )
            }

            if (error != null) {
                item("err") {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error
                    )
                }
            }

            if (isLoading && devices.isEmpty()) {
                item("loading") { LoadingState() }
            } else if (devices.isEmpty()) {
                item("none") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = colors.bgRaised,
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Text(
                            text = "No active Spotify Connect devices found. Open Spotify on your desktop, speaker, or phone, then tap Refresh.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(devices, key = { _, d -> d.id }) { _, device ->
                    val icon = when (device.type.lowercase()) {
                        "computer" -> Icons.Filled.Computer
                        "smartphone" -> Icons.Filled.Smartphone
                        "speaker" -> Icons.Filled.Speaker
                        else -> Icons.Filled.Devices
                    }
                    DeviceCard(
                        title = device.name,
                        subtitle = device.type + if (device.isActive) " · Active" else "",
                        icon = icon,
                        isActive = !isLocalActive && device.isActive,
                        onClick = { onSelectDevice(device) }
                    )
                }
            }

            if (volumePercent != null && !isLocalActive) {
                item("volume") {
                    Column(modifier = Modifier.padding(top = 16.dp)) {
                        Text(
                            text = "Remote volume ($volumePercent%)",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary
                        )
                        Slider(
                            value = volumePercent.toFloat(),
                            onValueChange = { onVolumeChange(it.toInt()) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.textPrimary,
                                activeTrackColor = colors.accent
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalMystifyColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (isActive) colors.accent.copy(alpha = 0.14f) else colors.bgRaised,
        border = BorderStroke(1.dp, if (isActive) colors.accent else colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isActive) colors.accent else colors.textPrimary,
                modifier = Modifier.size(26.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isActive) colors.accent else colors.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
            if (isActive) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Active device",
                    tint = colors.accent
                )
            }
        }
    }
}
