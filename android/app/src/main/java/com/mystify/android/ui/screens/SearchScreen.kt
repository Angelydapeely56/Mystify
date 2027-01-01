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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mystify.android.domain.model.AlbumSummary
import com.mystify.android.domain.model.ArtistSummary
import com.mystify.android.domain.model.PlaylistSummary
import com.mystify.android.domain.model.SearchResults
import com.mystify.android.domain.model.Track
import com.mystify.android.ui.components.ErrorState
import com.mystify.android.ui.components.LoadingState
import com.mystify.android.ui.components.MystifyArtwork
import com.mystify.android.ui.components.TrackRow
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifySpacing

private enum class SearchTab(val label: String) {
    ALL("All"),
    TRACKS("Songs"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    PLAYLISTS("Playlists")
}

@Composable
fun SearchScreen(
    query: String,
    results: SearchResults?,
    isLoading: Boolean,
    error: String?,
    currentTrackId: String?,
    isPlaying: Boolean,
    onQueryChange: (String) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onToggleLike: (Track) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    val colors = LocalMystifyColors.current
    var activeTab by remember { mutableStateOf(SearchTab.ALL) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MystifySpacing.ScreenPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Search",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary
            )
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Songs, artists, albums, or playlists") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = colors.textSecondary
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = "Clear search",
                                tint = colors.textSecondary
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.bgRaised,
                    unfocusedContainerColor = colors.bgRaised,
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.borderSubtle,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    focusedPlaceholderColor = colors.textSecondary,
                    unfocusedPlaceholderColor = colors.textSecondary
                )
            )

            if (query.isNotBlank()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchTab.entries) { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text(tab.label) },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accent,
                                selectedLabelColor = colors.inkOnAccent,
                                containerColor = colors.bgRaised,
                                labelColor = colors.textPrimary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = activeTab == tab,
                                borderColor = colors.borderSubtle,
                                selectedBorderColor = colors.accent
                            )
                        )
                    }
                }
            }
        }

        when {
            query.isBlank() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Search Spotify for any track, artist, album, or playlist.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary
                    )
                }
            }
            isLoading && results == null -> LoadingState()
            error != null && results == null -> ErrorState(
                message = error,
                onRetry = { onQueryChange(query) }
            )
            results != null && results.isEmpty -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No results for \"${results.query}\".",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary
                    )
                }
            }
            results != null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        bottom = MystifySpacing.BottomPlayerClearance,
                        top = 4.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if ((activeTab == SearchTab.ALL || activeTab == SearchTab.TRACKS) && results.tracks.isNotEmpty()) {
                        if (activeTab == SearchTab.ALL) {
                            item("h_tracks") { SectionHeader("Songs") }
                        }
                        items(
                            if (activeTab == SearchTab.ALL) results.tracks.take(6) else results.tracks,
                            key = { "t_${it.id}" }
                        ) { track ->
                            TrackRow(
                                track = track,
                                isCurrent = currentTrackId == track.id,
                                isPlaying = currentTrackId == track.id && isPlaying,
                                onClick = { onPlayTrack(track) },
                                onToggleLike = { onToggleLike(track) },
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }

                    if ((activeTab == SearchTab.ALL || activeTab == SearchTab.ARTISTS) && results.artists.isNotEmpty()) {
                        if (activeTab == SearchTab.ALL) {
                            item("h_artists") { SectionHeader("Artists") }
                        }
                        items(
                            if (activeTab == SearchTab.ALL) results.artists.take(5) else results.artists,
                            key = { "a_${it.id}" }
                        ) { artist ->
                            ArtistResultRow(artist = artist, onClick = { onOpenArtist(artist.id) })
                        }
                    }

                    if ((activeTab == SearchTab.ALL || activeTab == SearchTab.ALBUMS) && results.albums.isNotEmpty()) {
                        if (activeTab == SearchTab.ALL) {
                            item("h_albums") { SectionHeader("Albums") }
                        }
                        items(
                            if (activeTab == SearchTab.ALL) results.albums.take(5) else results.albums,
                            key = { "al_${it.id}" }
                        ) { album ->
                            AlbumResultRow(album = album, onClick = { onOpenAlbum(album.id) })
                        }
                    }

                    if ((activeTab == SearchTab.ALL || activeTab == SearchTab.PLAYLISTS) && results.playlists.isNotEmpty()) {
                        if (activeTab == SearchTab.ALL) {
                            item("h_playlists") { SectionHeader("Playlists") }
                        }
                        items(
                            if (activeTab == SearchTab.ALL) results.playlists.take(5) else results.playlists,
                            key = { "pl_${it.id}" }
                        ) { playlist ->
                            PlaylistResultRow(playlist = playlist, onClick = { onOpenPlaylist(playlist.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    val colors = LocalMystifyColors.current
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = colors.textPrimary,
        modifier = Modifier.padding(
            start = MystifySpacing.ScreenPadding,
            end = MystifySpacing.ScreenPadding,
            top = 12.dp,
            bottom = 4.dp
        )
    )
}

@Composable
private fun ArtistResultRow(artist: ArtistSummary, onClick: () -> Unit) {
    val colors = LocalMystifyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MystifySpacing.ScreenPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MystifyArtwork(url = artist.imageUrl, modifier = Modifier.size(48.dp), isCircular = true)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Artist",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun AlbumResultRow(album: AlbumSummary, onClick: () -> Unit) {
    val colors = LocalMystifyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MystifySpacing.ScreenPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MystifyArtwork(url = album.imageUrl, modifier = Modifier.size(48.dp), cornerRadius = 6.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.name,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${album.albumType.replaceFirstChar { it.uppercase() }} · ${album.artistLine}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun PlaylistResultRow(playlist: PlaylistSummary, onClick: () -> Unit) {
    val colors = LocalMystifyColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = colors.bgPanel.copy(alpha = 0f),
        border = BorderStroke(0.dp, colors.bgBase.copy(alpha = 0f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MystifyArtwork(url = playlist.imageUrl, modifier = Modifier.size(52.dp), cornerRadius = 8.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Playlist · ${playlist.ownerName.ifBlank { "${playlist.trackCount} songs" }}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
