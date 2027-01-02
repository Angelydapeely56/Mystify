package io.github.angelydapeely56.mystify.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val QUALITY_LABELS = listOf("Auto", "Low", "Normal", "High", "Very High", "Lossless")
private val PRO_LABELS = listOf("30", "60", "95", "150", "250", "400", "630", "1k", "2.4k", "4.8k", "8k", "15k")
private val BASIC_INDICES = listOf(1, 3, 5, 7, 8, 11)
private val EFFECT_LABELS = listOf("None", "Underwater", "Wave", "Lo-Fi", "Telephone", "Echo", "Chorus", "Reverb")

private val EQ_PRESETS: List<Pair<String, List<Float>>> = listOf(
    "Flat" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    "Bass" to listOf(5.5f, 5f, 4f, 2.5f, 1f, 0f, 0f, 0f, 0.5f, 1f, 1.5f, 1.5f),
    "Rock" to listOf(4f, 3.5f, 2f, 0f, -1.5f, -1f, 0.5f, 2f, 3f, 3.5f, 3.5f, 3f),
    "Pop" to listOf(-1f, 0f, 2f, 3.5f, 3.5f, 2f, 0f, -0.5f, 1f, 2f, 2.5f, 2f),
    "Electro" to listOf(5f, 4.5f, 2.5f, 0f, -1.5f, 0f, 1.5f, 2.5f, 3.5f, 4f, 4.5f, 4f),
    "Vocal" to listOf(-2f, -1.5f, -0.5f, 1f, 3f, 4f, 4f, 3f, 1.5f, 0f, -1f, -1.5f),
    "Night" to listOf(2.5f, 2f, 1f, 0f, -1f, -1f, -0.5f, 0f, -0.5f, -1.5f, -2f, -2.5f),
)

@Composable
fun AudioSettingsScreen(
    settings: AudioSettingsState,
    sleepMinutesLeft: Int?,
    sleepAtEnd: Boolean,
    bottomPadding: Dp,
    onUpdate: (AudioSettingsState) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onSetSleepAtEnd: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MystifyPalette.TextPrimary)
            }
            Text(
                "Audio & Equalizer",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MystifyPalette.TextPrimary,
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Audio Quality
            item {
                SettingsCard("Audio Quality") {
                    Text(
                        "Applies to the next track (Lossless if supported by your account).",
                        fontSize = 12.sp,
                        color = MystifyPalette.TextSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QUALITY_LABELS.forEachIndexed { idx, label ->
                            SelectablePill(label, settings.qualityIndex == idx) {
                                onUpdate(settings.copy(qualityIndex = idx))
                            }
                        }
                    }
                }
            }

            // Playback transitions & normalization
            item {
                SettingsCard("Playback") {
                    ToggleRow(
                        title = "Volume normalization",
                        subtitle = "Level tracks to -14 LUFS",
                        checked = settings.normalization,
                        onCheckedChange = { onUpdate(settings.copy(normalization = it)) },
                    )
                    Spacer(Modifier.height(8.dp))
                    ToggleRow(
                        title = "Gapless playback",
                        subtitle = "Seamless transitions between album tracks",
                        checked = settings.gapless,
                        onCheckedChange = { onUpdate(settings.copy(gapless = it)) },
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Crossfade", color = MystifyPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (settings.crossfadeSec == 0) "Off" else "${settings.crossfadeSec}s",
                            color = MystifyPalette.Lavender,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Slider(
                        value = settings.crossfadeSec.toFloat(),
                        onValueChange = { onUpdate(settings.copy(crossfadeSec = it.roundToInt())) },
                        valueRange = 0f..12f,
                        steps = 11,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = MystifyPalette.Lavender,
                            inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                        ),
                    )
                }
            }

            // Equalizer (6 / 12 bands + presets)
            item {
                SettingsCard("Equalizer") {
                    ToggleRow(
                        title = "Enable equalizer",
                        subtitle = if (settings.eqProMode) "PRO mode (12 bands)" else "Basic mode (6 bands)",
                        checked = settings.eqEnabled,
                        onCheckedChange = { onUpdate(settings.copy(eqEnabled = it)) },
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectablePill("6 bands", !settings.eqProMode) { onUpdate(settings.copy(eqProMode = false)) }
                        SelectablePill("12 bands (PRO)", settings.eqProMode) { onUpdate(settings.copy(eqProMode = true)) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EQ_PRESETS.forEach { (name, preset) ->
                            SelectablePill(name, false) {
                                onUpdate(settings.copy(eqEnabled = true, eqGains = preset))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val indices = if (settings.eqProMode) (0 until 12).toList() else BASIC_INDICES
                    indices.forEach { bandIdx ->
                        val gain = settings.eqGains.getOrElse(bandIdx) { 0f }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${PRO_LABELS[bandIdx]} Hz",
                                fontSize = 11.sp,
                                color = MystifyPalette.TextSecondary,
                                modifier = Modifier.width(48.dp),
                            )
                            Slider(
                                value = gain,
                                onValueChange = { newVal ->
                                    val next = settings.eqGains.toMutableList()
                                    next[bandIdx] = (newVal * 2f).roundToInt() / 2f
                                    onUpdate(settings.copy(eqGains = next))
                                },
                                valueRange = -6f..6f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = MystifyPalette.Lavender,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "%+.1f".format(gain),
                                fontSize = 11.sp,
                                color = if (gain == 0f) MystifyPalette.TextSecondary else MystifyPalette.Lavender,
                                modifier = Modifier.width(36.dp),
                            )
                        }
                    }
                }
            }

            // Audio Effects & Pitch shift
            item {
                SettingsCard("Effects & Pitch") {
                    Text("Audio effect", color = MystifyPalette.TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EFFECT_LABELS.forEachIndexed { idx, label ->
                            SelectablePill(label, settings.effectIndex == idx) {
                                onUpdate(settings.copy(effectIndex = idx))
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Pitch shift", color = MystifyPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (settings.pitchSemitones == 0f) "0 st" else "%+.0f st".format(settings.pitchSemitones),
                                color = MystifyPalette.Lavender,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (settings.pitchSemitones != 0f) {
                                Text(
                                    "Reset",
                                    color = MystifyPalette.TextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.clickable { onUpdate(settings.copy(pitchSemitones = 0f)) },
                                )
                            }
                        }
                    }
                    Slider(
                        value = settings.pitchSemitones,
                        onValueChange = { onUpdate(settings.copy(pitchSemitones = it.roundToInt().toFloat())) },
                        valueRange = -12f..12f,
                        steps = 23,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = MystifyPalette.Lavender,
                            inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                        ),
                    )
                }
            }

            // Sleep Timer
            item {
                SettingsCard("Sleep Timer") {
                    val status = when {
                        sleepAtEnd -> "Stops at the end of the current track"
                        sleepMinutesLeft != null -> "Stops in ~$sleepMinutesLeft min"
                        else -> "Off"
                    }
                    Text(status, fontSize = 12.sp, color = if (sleepAtEnd || sleepMinutesLeft != null) MystifyPalette.Lavender else MystifyPalette.TextSecondary)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SelectablePill("Off", !sleepAtEnd && sleepMinutesLeft == null) {
                            onSetSleepTimer(null)
                            onSetSleepAtEnd(false)
                        }
                        listOf(5, 15, 30, 45, 60).forEach { min ->
                            SelectablePill("${min}m", sleepMinutesLeft == min && !sleepAtEnd) {
                                onSetSleepAtEnd(false)
                                onSetSleepTimer(min)
                            }
                        }
                        SelectablePill("End of track", sleepAtEnd) {
                            onSetSleepTimer(null)
                            onSetSleepAtEnd(true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassSurface(corner = 20.dp, fill = MystifyPalette.GlassFill)
            .padding(16.dp),
    ) {
        Text(
            title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MystifyPalette.TextPrimary,
        )
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MystifyPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = MystifyPalette.TextSecondary, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF1A1430),
                checkedTrackColor = MystifyPalette.Lavender,
                uncheckedThumbColor = MystifyPalette.TextSecondary,
                uncheckedTrackColor = Color.White.copy(alpha = 0.1f),
            ),
        )
    }
}

@Composable
private fun SelectablePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .glassShape(
                shape = RoundedCornerShape(50.dp),
                fill = if (selected) MystifyPalette.Lavender else MystifyPalette.GlassFillStrong,
                borderColor = if (selected) Color.Transparent else MystifyPalette.GlassBorder,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color(0xFF1A1430) else MystifyPalette.TextPrimary,
        )
    }
}
