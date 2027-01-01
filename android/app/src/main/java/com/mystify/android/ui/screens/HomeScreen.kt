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
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mystify.android.R
import com.mystify.android.domain.model.AlbumSummary
import com.mystify.android.domain.model.HomeShelf
import com.mystify.android.domain.model.ShelfItem
import com.mystify.android.domain.model.UserProfile
import com.mystify.android.ui.components.ErrorState
import com.mystify.android.ui.components.LoadingState
import com.mystify.android.ui.components.MystifyArtwork
import com.mystify.android.ui.components.ShelfCard
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifySpacing
import java.util.Calendar

private enum class HomeFilter(val label: String) {
    ALL("All"),
    MUSIC("Music"),
    PLAYLISTS("Playlists")
}

@Composable
fun HomeScreen(
    profile: UserProfile?,
    shelves: List<HomeShelf>,
    newReleases: List<AlbumSummary>,
    isLoading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onOpenProfile: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenDevices: () -> Unit,
    onSelectShelfItem: (ShelfItem) -> Unit
) {
    val colors = LocalMystifyColors.current
    var filter by remember { mutableStateOf(HomeFilter.ALL) }
    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val filteredShelves = remember(shelves, filter) {
        when (filter) {
            HomeFilter.ALL -> shelves
            HomeFilter.MUSIC -> shelves.mapNotNull { shelf ->
                val items = shelf.items.filter { it is ShelfItem.AlbumItem || it is ShelfItem.TrackItem || it is ShelfItem.ArtistItem }
                if (items.isEmpty()) null else shelf.copy(items = items)
            }
            HomeFilter.PLAYLISTS -> shelves.mapNotNull { shelf ->
                val items = shelf.items.filterIsInstance<ShelfItem.PlaylistItem>()
                if (items.isEmpty()) null else shelf.copy(items = items)
            }
        }
    }

    val quickItems = remember(filteredShelves) {
        filteredShelves.flatMap { it.items }.distinctBy { it.id }.take(6)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            top = 12.dp,
            bottom = MystifySpacing.BottomPlayerClearance
        ),
        verticalArrangement = Arrangement.spacedBy(MystifySpacing.GroupGap)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MystifySpacing.ScreenPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (profile != null) {
                        Text(
                            text = profile.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh home",
                            tint = colors.textPrimary
                        )
                    }
                    IconButton(onClick = onOpenDevices, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Devices,
                            contentDescription = stringResource(R.string.cd_devices),
                            tint = colors.textPrimary
                        )
                    }
                    IconButton(onClick = onOpenProfile, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = stringResource(R.string.cd_profile),
                            tint = colors.textPrimary
                        )
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = colors.textPrimary
                        )
                    }
                }
            }
        }

        item(key = "filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MystifySpacing.ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HomeFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text(option.label) },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.accent,
                            selectedLabelColor = colors.inkOnAccent,
                            containerColor = colors.bgRaised,
                            labelColor = colors.textPrimary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = filter == option,
                            borderColor = colors.borderSubtle,
                            selectedBorderColor = colors.accent
                        )
                    )
                }
            }
        }

        if (isLoading && shelves.isEmpty() && newReleases.isEmpty()) {
            item(key = "loading") {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp)) {
                    LoadingState()
                }
            }
        } else if (error != null && shelves.isEmpty() && newReleases.isEmpty()) {
            item(key = "error") {
                ErrorState(message = error, onRetry = onRefresh)
            }
        } else {
            if (quickItems.isNotEmpty()) {
                item(key = "quick_grid") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = MystifySpacing.ScreenPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickItems.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { item ->
                                    QuickAccessTile(
                                        item = item,
                                        onClick = { onSelectShelfItem(item) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) {
                                    Box(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            if (newReleases.isNotEmpty() && filter != HomeFilter.PLAYLISTS) {
                item(key = "new_releases") {
                    ShelfSection(
                        title = "What's New",
                        subtitle = "Fresh albums, singles & EPs",
                        items = newReleases.map { ShelfItem.AlbumItem(it) },
                        onSelectShelfItem = onSelectShelfItem
                    )
                }
            }

            items(filteredShelves, key = { it.id }) { shelf ->
                ShelfSection(
                    title = shelf.title,
                    subtitle = shelf.subtitle,
                    items = shelf.items,
                    onSelectShelfItem = onSelectShelfItem
                )
            }
        }
    }
}

@Composable
private fun QuickAccessTile(
    item: ShelfItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMystifyColors.current
    Surface(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (colors.isGlass) colors.glassSurface else colors.bgRaised,
        border = BorderStroke(0.75.dp, colors.glassBorder)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(end = 10.dp)
        ) {
            MystifyArtwork(
                url = item.imageUrl,
                modifier = Modifier.size(56.dp),
                cornerRadius = 0.dp
            )
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ShelfSection(
    title: String,
    subtitle: String?,
    items: List<ShelfItem>,
    onSelectShelfItem: (ShelfItem) -> Unit
) {
    val colors = LocalMystifyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.padding(horizontal = MystifySpacing.ScreenPadding)) {
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(items, key = { it.id }) { item ->
                ShelfCard(
                    item = item,
                    onClick = { onSelectShelfItem(item) }
                )
            }
        }
    }
}
