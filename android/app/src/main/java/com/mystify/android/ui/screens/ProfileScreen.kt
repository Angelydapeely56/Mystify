package com.mystify.android.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mystify.android.R
import com.mystify.android.domain.model.PlaylistSummary
import com.mystify.android.domain.model.ProfileCustomization
import com.mystify.android.domain.model.ShelfItem
import com.mystify.android.domain.model.UserProfile
import com.mystify.android.ui.components.MystifyArtwork
import com.mystify.android.ui.components.MystifySurfacePanel
import com.mystify.android.ui.components.ShelfCard
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifySpacing

val AccentSwatchHexes = listOf(
    "#1ED760",
    "#F39ACF",
    "#CBA6F7",
    "#7AA2F7",
    "#38BDF8",
    "#FF8A5C",
    "#FF6B95",
    "#FABD2F",
    "#2AA198",
    "#E8E8E8"
)

fun parseHexColorOrNull(hex: String): Color? {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6 && clean.length != 8) return null
    val parsed = clean.toLongOrNull(16) ?: return null
    val argb = if (clean.length == 6) 0xFF000000L or parsed else parsed
    return Color(argb.toInt())
}

@Composable
fun ProfileScreen(
    profile: UserProfile?,
    customization: ProfileCustomization,
    playlists: List<PlaylistSummary>,
    savedAlbumCount: Int,
    followedArtistCount: Int,
    likedTrackCount: Int,
    onBack: () -> Unit,
    onSaveCustomization: (ProfileCustomization) -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    val colors = LocalMystifyColors.current
    val context = LocalContext.current
    var displayName by remember(customization.customDisplayName) {
        mutableStateOf(customization.customDisplayName)
    }
    var bio by remember(customization.bio) {
        mutableStateOf(customization.bio)
    }
    var accentHex by remember(customization.accentHex) {
        mutableStateOf(customization.accentHex)
    }
    var avatarUri by remember(customization.avatarUri) {
        mutableStateOf(customization.avatarUri)
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            avatarUri = persistPickedAvatar(context, uri) ?: avatarUri
        }
    }

    val shownName = displayName.ifBlank { profile?.displayName ?: "Local Listener" }
    val shownAvatar = avatarUri.ifBlank { profile?.imageUrl }
    val heroAccent = parseHexColorOrNull(accentHex) ?: colors.accent
    val pinnedPlaylists = remember(playlists, customization.pinnedPlaylistIds) {
        playlists.filter { it.id in customization.pinnedPlaylistIds }
    }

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
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = colors.textPrimary
                )
            }
            Text(
                text = "Custom Profile",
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
            item("header") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = colors.bgPanel,
                    border = BorderStroke(1.dp, heroAccent.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(heroAccent.copy(alpha = 0.24f), Color.Transparent)
                                )
                            )
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MystifyArtwork(
                            url = shownAvatar,
                            modifier = Modifier.size(92.dp),
                            isCircular = true
                        )
                        Text(
                            text = shownName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (bio.isNotBlank()) {
                            Text(
                                text = bio,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                        Text(
                            text = when {
                                profile?.isPremium == true -> "Spotify Premium"
                                profile != null -> "Spotify Free"
                                else -> "Offline Local Profile"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = heroAccent
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            ProfileStat("Playlists", playlists.size)
                            ProfileStat("Liked", likedTrackCount)
                            ProfileStat("Albums", savedAlbumCount)
                            ProfileStat("Artists", followedArtistCount)
                        }
                    }
                }
            }

            if (pinnedPlaylists.isNotEmpty()) {
                item("pinned") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Filled.PushPin,
                                contentDescription = null,
                                tint = heroAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Pinned playlists",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(pinnedPlaylists, key = { it.id }) { pl ->
                                ShelfCard(
                                    item = ShelfItem.PlaylistItem(pl),
                                    onClick = { onOpenPlaylist(pl.id) },
                                    cardWidth = 136.dp
                                )
                            }
                        }
                    }
                }
            }

            item("editor") {
                MystifySurfacePanel(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Customize profile",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            border = BorderStroke(1.dp, colors.borderSubtle)
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "  Choose avatar photo",
                                color = colors.textPrimary
                            )
                        }
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Display name override") },
                            placeholder = { Text(profile?.displayName ?: "Mystify Listener") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = bio,
                            onValueChange = { bio = it },
                            label = { Text("Bio or status note") },
                            placeholder = { Text("Late night synths & lossless mixes") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Profile accent",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary
                        )
                        AccentSwatchRow(
                            selectedHex = accentHex,
                            onSelectHex = { hex ->
                                accentHex = if (accentHex.equals(hex, ignoreCase = true)) "" else hex
                            }
                        )
                        Button(
                            onClick = {
                                onSaveCustomization(
                                    customization.copy(
                                        customDisplayName = displayName.trim(),
                                        bio = bio.trim(),
                                        accentHex = accentHex.trim(),
                                        avatarUri = avatarUri
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.inkOnAccent
                            ),
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Save profile")
                        }
                    }
                }
            }

            if (playlists.isNotEmpty()) {
                item("pin_picker") {
                    MystifySurfacePanel(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Pin playlists to profile",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            playlists.take(20).forEach { playlist ->
                                val isPinned = playlist.id in customization.pinnedPlaylistIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(role = Role.Checkbox) {
                                            val nextPins = if (isPinned) {
                                                customization.pinnedPlaylistIds - playlist.id
                                            } else {
                                                (customization.pinnedPlaylistIds + playlist.id).distinct()
                                            }
                                            onSaveCustomization(customization.copy(pinnedPlaylistIds = nextPins))
                                        }
                                        .padding(vertical = 8.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    MystifyArtwork(
                                        url = playlist.imageUrl,
                                        modifier = Modifier.size(40.dp),
                                        cornerRadius = 6.dp
                                    )
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = if (isPinned) Icons.Filled.Check else Icons.Filled.PushPin,
                                        contentDescription = if (isPinned) "Unpin" else "Pin",
                                        tint = if (isPinned) heroAccent else colors.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun persistPickedAvatar(context: Context, uri: Uri): String? {
    val maxBytes = 2L * 1024L * 1024L
    return runCatching {
        val stamp = System.currentTimeMillis()
        val target = File(context.filesDir, "profile_avatar_$stamp.img")
        val tmp = File(context.filesDir, "profile_avatar.tmp")
        var total = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { output ->
                val buf = ByteArray(8192)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) error("Avatar image too large")
                    output.write(buf, 0, read)
                }
            }
        } ?: return null
        if (total == 0L) {
            tmp.delete()
            return null
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        context.filesDir.listFiles { f ->
            f.name.startsWith("profile_avatar_") && f.name != target.name
        }?.forEach { it.delete() }
        Uri.fromFile(target).toString()
    }.getOrNull()
}

@Composable
private fun ProfileStat(label: String, count: Int) {
    val colors = LocalMystifyColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            color = colors.textPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary
        )
    }
}

@Composable
fun AccentSwatchRow(
    selectedHex: String,
    onSelectHex: (String) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(AccentSwatchHexes, key = { it }) { hex ->
            val swatch = parseHexColorOrNull(hex) ?: return@items
            val isSelected = selectedHex.equals(hex, ignoreCase = true)
            val luminanceCheck = Color(swatch.toArgb())
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.RadioButton) { onSelectHex(hex) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(luminanceCheck)
                        .border(
                            width = if (isSelected) 3.dp else 1.dp,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.25f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected color",
                            tint = com.mystify.android.ui.theme.contrastInkOn(swatch),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
