package com.mystify.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mystify.android.R
import com.mystify.android.domain.model.AlbumDetail
import com.mystify.android.domain.model.ArtistDetail
import com.mystify.android.domain.model.PlaylistCustomization
import com.mystify.android.domain.model.PlaylistDetail
import com.mystify.android.domain.model.ShelfItem
import com.mystify.android.domain.model.Track
import com.mystify.android.ui.components.ErrorState
import com.mystify.android.ui.components.LoadingState
import com.mystify.android.ui.components.MystifyArtwork
import com.mystify.android.ui.components.PrimaryPlayButton
import com.mystify.android.ui.components.ShelfCard
import com.mystify.android.ui.components.TrackRow
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifySpacing

@Composable
fun PlaylistDetailScreen(
    detail: PlaylistDetail?,
    customization: PlaylistCustomization = PlaylistCustomization(),
    isPinned: Boolean = false,
    isLoading: Boolean,
    error: String?,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onPlayTrack: (Track, String?) -> Unit,
    onToggleLike: (Track) -> Unit,
    onMoreTrack: (Track) -> Unit,
    onTogglePin: () -> Unit = {},
    onUpdatePlaylist: (name: String, description: String, custom: PlaylistCustomization) -> Unit = { _, _, _ -> }
) {
    val colors = LocalMystifyColors.current
    val customAccent = parseHexColorOrNull(customization.accentHex) ?: colors.accent
    var showEditDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        DetailTopBar(
            title = detail?.summary?.name ?: "Playlist",
            onBack = onBack,
            trailing = {
                if (detail != null) {
                    IconButton(onClick = onTogglePin, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (isPinned) "Unpin from profile" else "Pin to profile",
                            tint = if (isPinned) customAccent else colors.textPrimary
                        )
                    }
                    IconButton(onClick = { showEditDialog = true }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.cd_edit_playlist),
                            tint = colors.textPrimary
                        )
                    }
                }
            }
        )
        when {
            isLoading && detail == null -> LoadingState()
            error != null && detail == null -> ErrorState(message = error, onRetry = onRetry)
            detail != null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = MystifySpacing.BottomPlayerClearance)
                ) {
                    item("hero") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(customAccent.copy(alpha = 0.22f), Color.Transparent)
                                    )
                                )
                                .padding(horizontal = MystifySpacing.ScreenPadding, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            MystifyArtwork(
                                url = detail.summary.imageUrl,
                                modifier = Modifier.size(210.dp),
                                cornerRadius = 12.dp
                            )
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (customization.moodTag.isNotBlank()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = customAccent.copy(alpha = 0.22f),
                                        border = BorderStroke(1.dp, customAccent.copy(alpha = 0.55f))
                                    ) {
                                        Text(
                                            text = customization.moodTag,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.textPrimary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = detail.summary.name,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = colors.textPrimary
                                )
                                if (detail.summary.description.isNotBlank()) {
                                    Text(
                                        text = detail.summary.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (customization.bannerNote.isNotBlank()) {
                                    Text(
                                        text = customization.bannerNote,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = customAccent
                                    )
                                }
                                Text(
                                    text = "${detail.summary.ownerName.ifBlank { "Spotify" }} · ${detail.tracks.size} songs",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.End
                            ) {
                                IconButton(
                                    onClick = { onPlayAll(true) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Shuffle,
                                        contentDescription = stringResource(R.string.cd_shuffle),
                                        tint = colors.textPrimary
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                PrimaryPlayButton(
                                    isPlaying = isPlaying && detail.tracks.any { it.id == currentTrackId },
                                    onClick = { onPlayAll(false) }
                                )
                            }
                        }
                    }

                    itemsIndexed(detail.tracks, key = { idx, t -> "${idx}_${t.id}" }) { _, track ->
                        TrackRow(
                            track = track,
                            isCurrent = currentTrackId == track.id,
                            isPlaying = currentTrackId == track.id && isPlaying,
                            onClick = { onPlayTrack(track, detail.summary.uri) },
                            onToggleLike = { onToggleLike(track) },
                            onMoreClick = { onMoreTrack(track) },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
        }
    }

    if (showEditDialog && detail != null) {
        val moodOptions = listOf("Focus", "Chill", "Workout", "Late Night", "Road Trip", "Favorites")
        var name by remember(detail.summary.name) { mutableStateOf(detail.summary.name) }
        var description by remember(detail.summary.description) { mutableStateOf(detail.summary.description) }
        var moodTag by remember(customization.moodTag) { mutableStateOf(customization.moodTag) }
        var bannerNote by remember(customization.bannerNote) { mutableStateOf(customization.bannerNote) }
        var accentHex by remember(customization.accentHex) { mutableStateOf(customization.accentHex) }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = colors.bgRaised,
            title = { Text("Customize playlist", color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bannerNote,
                        onValueChange = { bannerNote = it },
                        label = { Text("Custom note / vibe") },
                        placeholder = { Text("Best on headphones") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Mood tag", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(moodOptions) { mood ->
                            FilterChip(
                                selected = moodTag == mood,
                                onClick = { moodTag = if (moodTag == mood) "" else mood },
                                label = { Text(mood) },
                                shape = CircleShape
                            )
                        }
                    }
                    Text("Playlist accent", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    AccentSwatchRow(
                        selectedHex = accentHex,
                        onSelectHex = { hex ->
                            accentHex = if (accentHex.equals(hex, ignoreCase = true)) "" else hex
                        }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onUpdatePlaylist(
                                name.trim(),
                                description.trim(),
                                PlaylistCustomization(
                                    accentHex = accentHex.trim(),
                                    moodTag = moodTag.trim(),
                                    bannerNote = bannerNote.trim()
                                )
                            )
                            showEditDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.inkOnAccent
                    )
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
fun LikedSongsScreen(
    tracks: List<Track>,
    isLoading: Boolean,
    error: String?,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onToggleLike: (Track) -> Unit,
    onMoreTrack: (Track) -> Unit
) {
    val colors = LocalMystifyColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        DetailTopBar(title = "Liked Songs", onBack = onBack)
        when {
            isLoading && tracks.isEmpty() -> LoadingState()
            error != null && tracks.isEmpty() -> ErrorState(message = error, onRetry = onRetry)
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = MystifySpacing.BottomPlayerClearance)
                ) {
                    item("hero") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = MystifySpacing.ScreenPadding, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(88.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF450AF5), Color(0xFFC4EFD9))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Favorite,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Liked Songs",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "${tracks.size} saved songs",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                            }
                            PrimaryPlayButton(
                                isPlaying = isPlaying && tracks.any { it.id == currentTrackId },
                                onClick = { onPlayAll(false) }
                            )
                        }
                    }

                    if (tracks.isEmpty()) {
                        item("empty") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Songs you like will show up here.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    } else {
                        itemsIndexed(tracks, key = { idx, t -> "${idx}_${t.id}" }) { _, track ->
                            TrackRow(
                                track = track,
                                isCurrent = currentTrackId == track.id,
                                isPlaying = currentTrackId == track.id && isPlaying,
                                onClick = { onPlayTrack(track) },
                                onToggleLike = { onToggleLike(track) },
                                onMoreClick = { onMoreTrack(track) },
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AlbumDetailScreen(
    detail: AlbumDetail?,
    isLoading: Boolean,
    error: String?,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onToggleSave: () -> Unit,
    onPlayTrack: (Track, String?) -> Unit,
    onToggleLike: (Track) -> Unit,
    onOpenArtist: (String) -> Unit
) {
    val colors = LocalMystifyColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        DetailTopBar(title = detail?.summary?.name ?: "Album", onBack = onBack)
        when {
            isLoading && detail == null -> LoadingState()
            error != null && detail == null -> ErrorState(message = error, onRetry = onRetry)
            detail != null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = MystifySpacing.BottomPlayerClearance)
                ) {
                    item("hero") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = MystifySpacing.ScreenPadding, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            MystifyArtwork(
                                url = detail.summary.imageUrl,
                                modifier = Modifier.size(216.dp),
                                cornerRadius = 12.dp
                            )
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = detail.summary.name,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = detail.summary.artistLine,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textSecondary,
                                    modifier = detail.summary.artists.firstOrNull()?.id?.let { artistId ->
                                        Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onOpenArtist(artistId) }
                                            .padding(vertical = 2.dp)
                                    } ?: Modifier
                                )
                                Text(
                                    text = listOfNotNull(
                                        detail.summary.albumType.replaceFirstChar { it.uppercase() },
                                        detail.summary.releaseDate?.take(4),
                                        "${detail.tracks.size} songs"
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(onClick = onToggleSave, modifier = Modifier.size(48.dp)) {
                                    Icon(
                                        imageVector = if (detail.isSaved) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = if (detail.isSaved) "Remove saved album" else "Save album",
                                        tint = if (detail.isSaved) colors.accent else colors.textPrimary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onPlayAll(true) }, modifier = Modifier.size(48.dp)) {
                                        Icon(
                                            imageVector = Icons.Filled.Shuffle,
                                            contentDescription = stringResource(R.string.cd_shuffle),
                                            tint = colors.textPrimary
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    PrimaryPlayButton(
                                        isPlaying = isPlaying && detail.tracks.any { it.id == currentTrackId },
                                        onClick = { onPlayAll(false) }
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(detail.tracks, key = { idx, t -> "${idx}_${t.id}" }) { index, track ->
                        TrackRow(
                            track = track,
                            isCurrent = currentTrackId == track.id,
                            isPlaying = currentTrackId == track.id && isPlaying,
                            indexLabel = (index + 1).toString(),
                            onClick = { onPlayTrack(track, detail.summary.uri) },
                            onToggleLike = { onToggleLike(track) },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    if (!detail.label.isNullOrBlank()) {
                        item("label") {
                            Text(
                                text = detail.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(MystifySpacing.ScreenPadding)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistDetailScreen(
    detail: ArtistDetail?,
    isLoading: Boolean,
    error: String?,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleFollow: () -> Unit,
    onPlayTopTracks: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onToggleLike: (Track) -> Unit,
    onOpenAlbum: (String) -> Unit
) {
    val colors = LocalMystifyColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        DetailTopBar(title = detail?.name ?: "Artist", onBack = onBack)
        when {
            isLoading && detail == null -> LoadingState()
            error != null && detail == null -> ErrorState(message = error, onRetry = onRetry)
            detail != null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = MystifySpacing.BottomPlayerClearance)
                ) {
                    item("hero") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = MystifySpacing.ScreenPadding, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MystifyArtwork(
                                url = detail.imageUrl,
                                modifier = Modifier.size(164.dp),
                                isCircular = true
                            )
                            Text(
                                text = detail.name,
                                style = MaterialTheme.typography.headlineLarge,
                                color = colors.textPrimary
                            )
                            if (detail.followers > 0) {
                                Text(
                                    text = "${formatFollowers(detail.followers)} followers",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                OutlinedButton(
                                    onClick = onToggleFollow,
                                    shape = CircleShape,
                                    border = BorderStroke(
                                        1.dp,
                                        if (detail.isFollowing) colors.accent else colors.borderSubtle
                                    ),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = if (detail.isFollowing) colors.accent else colors.textPrimary
                                    )
                                ) {
                                    Text(if (detail.isFollowing) "Following" else "Follow")
                                }
                                PrimaryPlayButton(
                                    isPlaying = isPlaying && detail.topTracks.any { it.id == currentTrackId },
                                    onClick = onPlayTopTracks
                                )
                            }
                        }
                    }

                    if (detail.topTracks.isNotEmpty()) {
                        item("h_top") {
                            Text(
                                text = "Popular",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary,
                                modifier = Modifier.padding(
                                    horizontal = MystifySpacing.ScreenPadding,
                                    vertical = 8.dp
                                )
                            )
                        }
                        itemsIndexed(detail.topTracks.take(10), key = { idx, t -> "${idx}_${t.id}" }) { index, track ->
                            TrackRow(
                                track = track,
                                isCurrent = currentTrackId == track.id,
                                isPlaying = currentTrackId == track.id && isPlaying,
                                indexLabel = (index + 1).toString(),
                                onClick = { onPlayTrack(track) },
                                onToggleLike = { onToggleLike(track) },
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }

                    if (detail.albums.isNotEmpty()) {
                        item("h_albums") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Discography",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = MystifySpacing.ScreenPadding)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(detail.albums, key = { it.id }) { album ->
                                        ShelfCard(
                                            item = ShelfItem.AlbumItem(album),
                                            onClick = { onOpenAlbum(album.id) }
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
}

@Composable
private fun DetailTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    val colors = LocalMystifyColors.current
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
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        trailing()
    }
}

private fun formatFollowers(count: Long): String = when {
    count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000.0)
    count >= 1_000 -> String.format("%.1fK", count / 1_000.0)
    else -> count.toString()
}
