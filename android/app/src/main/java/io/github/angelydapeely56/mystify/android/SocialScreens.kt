package io.github.angelydapeely56.mystify.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

@Composable
fun FriendsScreen(
    friends: List<FriendActivityItem>,
    loading: Boolean,
    error: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPlayTrack: (String) -> Unit,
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
                "Friend Activity",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MystifyPalette.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = MystifyPalette.TextPrimary)
            }
        }

        when {
            loading && friends.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MystifyPalette.Lavender)
            }
            error != null -> Text(error, color = MystifyPalette.Danger, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
            friends.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Filled.People, null, tint = MystifyPalette.TextSecondary, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(10.dp))
                Text("No recent friend activity", color = MystifyPalette.TextSecondary, fontSize = 14.sp)
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(friends) { f ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassSurface(corner = 16.dp, fill = MystifyPalette.GlassFill)
                            .clickable(enabled = f.trackUri.isNotEmpty()) { onPlayTrack(f.trackUri) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MystifyPalette.GlassFillStrong),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (f.avatarUrl.isNotEmpty()) {
                                AsyncImage(
                                    model = f.avatarUrl,
                                    contentDescription = f.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(Icons.Filled.Person, null, tint = MystifyPalette.TextSecondary)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    f.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MystifyPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(Modifier.width(8.dp))
                                if (f.listeningNow) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF4ADE80))
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    if (f.listeningNow) "now" else f.age,
                                    fontSize = 11.sp,
                                    color = if (f.listeningNow) Color(0xFF4ADE80) else MystifyPalette.TextSecondary,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${f.trackTitle} — ${f.artist}",
                                fontSize = 13.sp,
                                color = MystifyPalette.Lavender,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (f.contextName.isNotEmpty()) {
                                Text(
                                    f.contextName,
                                    fontSize = 11.sp,
                                    color = MystifyPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MystifyPalette.GlassFillStrong),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (f.artUrl.isNotEmpty()) {
                                AsyncImage(
                                    model = f.artUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(Icons.Filled.MusicNote, null, tint = MystifyPalette.TextSecondary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NewReleasesScreen(
    items: List<LibraryItem>,
    loading: Boolean,
    error: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenAlbum: (String) -> Unit,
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
                "New Releases",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MystifyPalette.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = MystifyPalette.TextPrimary)
            }
        }

        when {
            loading && items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MystifyPalette.Lavender)
            }
            error != null -> Text(error, color = MystifyPalette.Danger, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
            items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No recent releases found", color = MystifyPalette.TextSecondary)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(items) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenAlbum(item.uri) }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .glassSurface(corner = 16.dp, fill = MystifyPalette.GlassFillStrong),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (item.artUrl.isNotEmpty()) {
                                AsyncImage(
                                    model = item.artUrl,
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(16.dp)),
                                )
                            } else {
                                Icon(Icons.Filled.Album, null, tint = MystifyPalette.TextSecondary, modifier = Modifier.size(40.dp))
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(
                            item.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MystifyPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.subtitle.isNotEmpty()) {
                            Text(
                                item.subtitle,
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
}
