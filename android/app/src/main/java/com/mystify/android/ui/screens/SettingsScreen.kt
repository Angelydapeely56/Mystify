package com.mystify.android.ui.screens

import com.mystify.android.BuildConfig
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mystify.android.R
import com.mystify.android.domain.model.AppSettings
import com.mystify.android.domain.model.AudioQuality
import com.mystify.android.domain.model.Skin
import com.mystify.android.domain.model.UserProfile
import com.mystify.android.ui.components.MystifyArtwork
import com.mystify.android.ui.components.MystifySurfacePanel
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifyPresets
import com.mystify.android.ui.theme.MystifySpacing

@Composable
fun SettingsScreen(
    settings: AppSettings,
    profile: UserProfile?,
    configuredClientId: String,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit = {},
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSaveClientId: (String) -> Unit,
    onSignIn: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val colors = LocalMystifyColors.current
    var clientIdInput by remember(configuredClientId) { mutableStateOf(configuredClientId) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = colors.textPrimary)
            }
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = MystifySpacing.ScreenPadding,
                end = MystifySpacing.ScreenPadding,
                top = 8.dp,
                bottom = MystifySpacing.BottomPlayerClearance
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (profile != null) {
                item("account") {
                    MystifySurfacePanel(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenProfile() }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MystifyArtwork(
                                url = profile.imageUrl,
                                modifier = Modifier.size(48.dp),
                                isCircular = true
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = if (profile.isPremium) "Spotify Premium" else "Spotify Free",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (profile.isPremium) colors.accent else colors.textSecondary
                                )
                            }
                            OutlinedButton(
                                onClick = onSignOut,
                                border = BorderStroke(1.dp, colors.borderSubtle)
                            ) {
                                Text("Sign out", color = colors.textPrimary)
                            }
                        }
                    }
                }
            } else {
                item("account_guest") {
                    MystifySurfacePanel(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Local guest mode",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Sign in to sync Spotify library and Connect",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                            }
                            Button(
                                onClick = onSignIn,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.inkOnAccent
                                )
                            ) {
                                Text("Sign in")
                            }
                        }
                    }
                }
            }

            item("appearance") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Skin.entries.forEach { skin ->
                            val label = if (skin == Skin.GLASS) "Liquid Glass" else "Flat Mystify"
                            FilterChip(
                                selected = settings.skin == skin,
                                onClick = { onUpdateSettings { it.copy(skin = skin) } },
                                label = { Text(label) },
                                shape = CircleShape,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.accent,
                                    selectedLabelColor = colors.inkOnAccent,
                                    containerColor = colors.bgRaised,
                                    labelColor = colors.textPrimary
                                )
                            )
                        }
                    }

                    Text("Theme Gallery", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(MystifyPresets.gallery, key = { it.id }) { preset ->
                            val isSelected = settings.presetId == preset.id
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.RadioButton) {
                                        onUpdateSettings { it.copy(presetId = preset.id) }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = preset.panel,
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) colors.accent else colors.borderSubtle
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(preset.base))
                                        Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(preset.raised))
                                        Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(preset.accent))
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (isSelected) {
                                            Icon(Icons.Filled.Check, contentDescription = null, tint = preset.accent, modifier = Modifier.size(14.dp))
                                        }
                                        Text(
                                            text = preset.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = preset.text
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (settings.skin == Skin.GLASS) {
                        Column {
                            Text(
                                text = "Glass opacity (${(settings.glassOpacity * 100).toInt()}%)",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary
                            )
                            Slider(
                                value = settings.glassOpacity,
                                onValueChange = { value ->
                                    onUpdateSettings { it.copy(glassOpacity = value) }
                                },
                                valueRange = 0.35f..0.92f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.textPrimary,
                                    activeTrackColor = colors.accent
                                )
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = "Dynamic accent",
                        subtitle = "Tint controls based on current artwork when available",
                        checked = settings.dynamicAccent,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(dynamicAccent = checked) } }
                    )
                }
            }

            item("playback") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Playback", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text("Preferred streaming quality", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AudioQuality.entries) { quality ->
                            FilterChip(
                                selected = settings.audioQuality == quality,
                                onClick = { onUpdateSettings { it.copy(audioQuality = quality) } },
                                label = {
                                    Text(
                                        quality.name.replace("_", " ").lowercase()
                                            .replaceFirstChar { it.uppercase() }
                                    )
                                },
                                shape = CircleShape,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.accent,
                                    selectedLabelColor = colors.inkOnAccent,
                                    containerColor = colors.bgRaised,
                                    labelColor = colors.textPrimary
                                )
                            )
                        }
                    }
                    SettingsSwitchRow(
                        title = "Keep queue when changing song",
                        subtitle = "Preserve queued items when switching playlists",
                        checked = settings.keepQueueOnSwitch,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(keepQueueOnSwitch = checked) } }
                    )
                    SettingsSwitchRow(
                        title = "Offline mode",
                        subtitle = "Use local files and skip Spotify network calls",
                        checked = settings.offlineMode,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(offlineMode = checked) } }
                    )
                }
            }

            item("oauth") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Spotify API Configuration", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    OutlinedTextField(
                        value = clientIdInput,
                        onValueChange = { clientIdInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Spotify Client ID") },
                        supportingText = { Text("Redirect URI: ${BuildConfig.SPOTIFY_REDIRECT_URI}") },
                        singleLine = true
                    )
                    Button(
                        onClick = { onSaveClientId(clientIdInput.trim()) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.inkOnAccent
                        )
                    ) {
                        Text("Save Client ID")
                    }
                }
            }

            item("about") {
                MystifySurfacePanel(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Mystify for Android · 0.10.3",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Spotify library, search, playlists, synced lyrics, and Connect remote playback run through the Spotify Web API and LRCLIB. Local files (MP3, FLAC, OGG, WAV, M4A) play directly on this phone via Media3.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalMystifyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.inkOnAccent,
                checkedTrackColor = colors.accent
            )
        )
    }
}
