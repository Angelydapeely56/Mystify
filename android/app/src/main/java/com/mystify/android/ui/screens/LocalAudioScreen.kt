package com.mystify.android.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mystify.android.R
import com.mystify.android.domain.model.Track
import com.mystify.android.ui.components.LoadingState
import com.mystify.android.ui.components.TrackRow
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifySpacing

@Composable
fun LocalAudioScreen(
    tracks: List<Track>,
    isLoading: Boolean,
    error: String?,
    currentTrackId: String?,
    isPlaying: Boolean,
    onScanLocal: () -> Unit,
    onPlayLocalTrack: (Track) -> Unit,
    onOpenProfile: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    val colors = LocalMystifyColors.current
    val context = LocalContext.current
    var permissionDenied by remember { mutableStateOf(false) }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    LaunchedEffect(audioPermission) {
        val granted = ContextCompat.checkSelfPermission(context, audioPermission) ==
            PackageManager.PERMISSION_GRANTED
        if (granted && tracks.isEmpty() && !isLoading) {
            onScanLocal()
        }
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionDenied = !granted
        if (granted) onScanLocal()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = MystifySpacing.ScreenPadding, end = 8.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Local Files",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = "MP3, FLAC, OGG, WAV & M4A on this phone",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
            Row {
                IconButton(
                    onClick = { launcher.launch(audioPermission) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Scan local music", tint = colors.textPrimary)
                }
                IconButton(
                    onClick = onOpenProfile,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Person, contentDescription = stringResource(R.string.cd_profile), tint = colors.textPrimary)
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.cd_settings), tint = colors.textPrimary)
                }
            }
        }

        when {
            isLoading && tracks.isEmpty() -> LoadingState()
            tracks.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = when {
                                permissionDenied -> "Audio permission is needed to scan songs stored on this phone."
                                error != null -> error
                                else -> "Tap below to scan your phone for offline music files."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { launcher.launch(audioPermission) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.inkOnAccent
                            )
                        ) {
                            Text("Scan local music")
                        }
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = MystifySpacing.BottomPlayerClearance)
                ) {
                    items(tracks, key = { it.id }) { track ->
                        TrackRow(
                            track = track,
                            isCurrent = currentTrackId == track.id,
                            isPlaying = currentTrackId == track.id && isPlaying,
                            onClick = { onPlayLocalTrack(track) },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
