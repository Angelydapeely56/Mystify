package io.github.angelydapeely56.mystify.android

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
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

@Composable
fun ArtistPageScreen(
    artist: ArtistPageData,
    currentTrackUri: String,
    likedMap: Map<String, Boolean>,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayTopIndex: (Int) -> Unit,
    onToggleLike: (String) -> Unit,
    onAddToPlaylist: (String) -> Unit,
    onQueueTrack: (String, Boolean) -> Unit,
    onOpenAlbum: (String) -> Unit,
    trackRowContent: @Composable (TrackItem, Boolean, Boolean, () -> Unit, () -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit,
) {
    val tint = ambientColorFromRgb(artist.color, MystifyPalette.AmbientDefault)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(tint.copy(alpha = 0.65f), MystifyPalette.BgBase, MystifyPalette.BgBase))
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding),
        ) {
            // Hero image with gradient overlay
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                ) {
                    val hero = artist.headerUrl.ifEmpty { artist.artUrl }
                    if (hero.isNotEmpty()) {
                        AsyncImage(
                            model = hero,
                            contentDescription = artist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.35f),
                                        Color.Transparent,
                                        MystifyPalette.BgBase.copy(alpha = 0.92f),
                                    )
                                )
                            )
                    )
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f)),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        if (artist.verified) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Verified, null, tint = MystifyPalette.Lavender, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Verified artist", fontSize = 11.sp, color = MystifyPalette.Lavender)
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        Text(
                            artist.name,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        val stats = buildString {
                            if (artist.monthlyListeners > 0) {
                                append("${formatCompactCount(artist.monthlyListeners)} monthly listeners")
                            }
                            if (artist.followers > 0) {
                                if (isNotEmpty()) append(" • ")
                                append("${formatCompactCount(artist.followers)} followers")
                            }
                        }
                        if (stats.isNotEmpty()) {
                            Text(stats, fontSize = 12.sp, color = Color.White.copy(alpha = 0.78f))
                        }
                    }
                }
            }

            if (artist.topTracks.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Popular tracks",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = MystifyPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { onPlayTopIndex(0) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MystifyPalette.Lavender,
                                contentColor = Color(0xFF1A1430),
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            modifier = Modifier.height(38.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                itemsIndexed(artist.topTracks) { index, track ->
                    trackRowContent(
                        track,
                        track.uri == currentTrackUri,
                        likedMap[track.uri] == true,
                        { onPlayTopIndex(index) },
                        { onToggleLike(track.uri) },
                        { onAddToPlaylist(track.uri) },
                        { onQueueTrack(track.uri, true) },
                        { onQueueTrack(track.uri, false) },
                    )
                }
            }

            if (artist.albums.isNotEmpty()) {
                item { ReleaseCarousel("Albums", artist.albums, onOpenAlbum) }
            }
            if (artist.singles.isNotEmpty()) {
                item { ReleaseCarousel("Singles & EPs", artist.singles, onOpenAlbum) }
            }
            if (artist.compilations.isNotEmpty()) {
                item { ReleaseCarousel("Compilations", artist.compilations, onOpenAlbum) }
            }
            if (artist.appearsOn.isNotEmpty()) {
                item { ReleaseCarousel("Appears on", artist.appearsOn, onOpenAlbum) }
            }

            if (artist.bio.isNotBlank()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                            .glassSurface(corner = 18.dp, fill = MystifyPalette.GlassFill)
                            .padding(16.dp)
                    ) {
                        Text(
                            "About",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MystifyPalette.TextPrimary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            artist.bio,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MystifyPalette.TextSecondary,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseCarousel(
    title: String,
    items: List<LibraryItem>,
    onOpenAlbum: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Text(
            title,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = MystifyPalette.TextPrimary,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items) { album ->
                Column(
                    modifier = Modifier
                        .width(138.dp)
                        .clickable { onOpenAlbum(album.uri) }
                ) {
                    Box(
                        modifier = Modifier
                            .size(138.dp)
                            .glassSurface(corner = 14.dp, fill = MystifyPalette.GlassFillStrong),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (album.artUrl.isNotEmpty()) {
                            AsyncImage(
                                model = album.artUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp)),
                            )
                        } else {
                            Icon(Icons.Filled.Album, null, tint = MystifyPalette.TextSecondary, modifier = Modifier.size(36.dp))
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(
                        album.name,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MystifyPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (album.subtitle.isNotEmpty()) {
                        Text(
                            album.subtitle,
                            fontSize = 11.sp,
                            color = MystifyPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun formatCompactCount(n: Long): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0)
    n >= 1_000 -> "%.1fK".format(n / 1_000.0)
    else -> n.toString()
}
