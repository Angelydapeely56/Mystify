package io.github.angelydapeely56.mystify.android

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun NowPlayingScreen(
    state: PlaybackState,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDismiss: () -> Unit,
    onTogglePause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenEqualizer: () -> Unit,
) {
    // 0 = Cover, 1 = Lyrics, 2 = Queue
    var mode by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragPos by remember { mutableFloatStateOf(0f) }

    var lyrics by remember(state.uri) { mutableStateOf<LyricsResult?>(null) }
    var lyricsLoading by remember(state.uri) { mutableStateOf(false) }

    var queue by remember { mutableStateOf<QueueResult?>(null) }
    var queueRefreshKey by remember { mutableIntStateOf(0) }

    val rawTint = ambientColorFromRgb(state.color, MystifyPalette.AmbientDefault)
    val tint by animateColorAsState(targetValue = rawTint, animationSpec = tween(600), label = "playerTint")

    LaunchedEffect(mode, state.uri) {
        if (mode == 1 && state.uri.isNotEmpty() && lyrics == null) {
            lyricsLoading = true
            lyrics = withContext(Dispatchers.IO) { MystifyCore.loadLyrics(state.uri) }
            lyricsLoading = false
        }
    }

    LaunchedEffect(mode, state.uri, state.queuedCount, queueRefreshKey) {
        if (mode == 2) {
            queue = withContext(Dispatchers.IO) { MystifyCore.getQueue() }
        }
    }

    val sliderValue = if (dragging) {
        dragPos
    } else if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        tint.copy(alpha = 0.96f),
                        lerp(tint, MystifyPalette.BgBase, 0.55f),
                        MystifyPalette.BgBase,
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Collapse",
                        tint = MystifyPalette.TextPrimary,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = when (mode) {
                            1 -> "Lyrics"
                            2 -> "Queue"
                            else -> state.album.ifEmpty { "Now playing" }
                        },
                        color = MystifyPalette.TextPrimary.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.formatLabel.isNotEmpty() && mode == 0) {
                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .glassSurface(corner = 50.dp, fill = Color.White.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                state.formatLabel,
                                color = MystifyPalette.Lavender,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                IconButton(onClick = onOpenEqualizer) {
                    Icon(
                        Icons.Filled.Equalizer,
                        contentDescription = "Equalizer",
                        tint = MystifyPalette.TextPrimary.copy(alpha = 0.78f),
                    )
                }
                IconButton(onClick = { mode = if (mode == 1) 0 else 1 }) {
                    Icon(
                        Icons.Filled.Lyrics,
                        contentDescription = "Lyrics",
                        tint = if (mode == 1) MystifyPalette.Lavender else MystifyPalette.TextPrimary.copy(alpha = 0.7f),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Main content area: Cover / Lyrics / Queue
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                when (mode) {
                    0 -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .aspectRatio(1f)
                                .glassSurface(corner = 24.dp, fill = MystifyPalette.GlassFillStrong),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state.artUrl.isNotEmpty()) {
                                AsyncImage(
                                    model = state.artUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(24.dp)),
                                )
                            } else {
                                Icon(
                                    Icons.Filled.MusicNote,
                                    null,
                                    tint = MystifyPalette.TextSecondary,
                                    modifier = Modifier.size(72.dp),
                                )
                            }
                        }
                    }

                    1 -> {
                        LyricsView(
                            lyrics = lyrics,
                            loading = lyricsLoading,
                            positionMs = state.positionMs,
                            onSeekLine = onSeek,
                        )
                    }

                    2 -> {
                        QueueView(
                            queue = queue,
                            onPlay = { idx ->
                                MystifyCore.playUpcoming(idx)
                                queueRefreshKey++
                            },
                            onRemove = { idx ->
                                MystifyCore.removeUpcoming(idx)
                                queueRefreshKey++
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Track info + Like heart
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        state.title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MystifyPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.downloaded) {
                            Icon(
                                Icons.Filled.ArrowCircleDown,
                                contentDescription = "Downloaded offline",
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            state.artist,
                            fontSize = 15.sp,
                            color = MystifyPalette.TextPrimary.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onAddToPlaylist) {
                    Icon(
                        Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = "Add to playlist",
                        tint = MystifyPalette.TextPrimary.copy(alpha = 0.85f),
                        modifier = Modifier.size(28.dp),
                    )
                }
                IconButton(onClick = onToggleLike) {
                    Icon(
                        if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (isLiked) MystifyPalette.Rose else MystifyPalette.TextPrimary.copy(alpha = 0.8f),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            if (state.error.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    state.error,
                    color = MystifyPalette.Danger,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(10.dp))

            // Seek slider
            Slider(
                value = sliderValue,
                onValueChange = {
                    dragging = true
                    dragPos = it
                },
                onValueChangeFinished = {
                    onSeek((dragPos * state.durationMs).toLong())
                    dragging = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = MystifyPalette.Lavender,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val displayMs = if (dragging) (dragPos * state.durationMs).toLong() else state.positionMs
                Text(formatMs(displayMs), color = MystifyPalette.TextPrimary.copy(alpha = 0.65f), fontSize = 12.sp)
                Text(formatMs(state.durationMs), color = MystifyPalette.TextPrimary.copy(alpha = 0.65f), fontSize = 12.sp)
            }

            Spacer(Modifier.height(10.dp))

            // Transport controls (Mystify lavender-white center Play button)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        Icons.Filled.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.shuffle) MystifyPalette.Lavender else MystifyPalette.TextPrimary.copy(alpha = 0.65f),
                    )
                }
                IconButton(onClick = onPrev, modifier = Modifier.size(52.dp)) {
                    Icon(
                        Icons.Filled.SkipPrevious,
                        contentDescription = "Previous",
                        tint = MystifyPalette.TextPrimary,
                        modifier = Modifier.size(38.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(70.dp)
                        .clip(CircleShape)
                        .background(MystifyPalette.Lavender)
                        .clickable(onClick = onTogglePause),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = Color(0xFF1A1430),
                            strokeWidth = 3.dp,
                        )
                    } else {
                        Icon(
                            if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color(0xFF1A1430),
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = "Next",
                        tint = MystifyPalette.TextPrimary,
                        modifier = Modifier.size(38.dp),
                    )
                }
                IconButton(onClick = onCycleRepeat) {
                    Icon(
                        if (state.repeat == "track") Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        contentDescription = "Repeat",
                        tint = if (state.repeat == "off") MystifyPalette.TextPrimary.copy(alpha = 0.65f) else MystifyPalette.Lavender,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Mode switcher pills (Cover / Lyrics / Queue) + A/B repeat button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .glassSurface(corner = 50.dp, fill = Color.White.copy(alpha = 0.08f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ModePill("Cover", selected = mode == 0) { mode = 0 }
                    ModePill("Lyrics", selected = mode == 1) { mode = 1 }
                    ModePill(
                        if (state.queuedCount > 0) "Queue (${state.queuedCount})" else "Queue",
                        selected = mode == 2,
                    ) { mode = 2 }
                }
                val abLabel = when (state.abState) {
                    "start" -> "A:${formatMs(state.abStartMs)}"
                    "active" -> "A–B"
                    else -> "A/B"
                }
                Box(
                    modifier = Modifier
                        .glassSurface(
                            corner = 50.dp,
                            fill = if (state.abState != "off") MystifyPalette.Lavender else Color.White.copy(alpha = 0.08f),
                        )
                        .clickable {
                            when (state.abState) {
                                "off" -> MystifyCore.setAbRepeat(0)
                                "start" -> MystifyCore.setAbRepeat(1)
                                else -> MystifyCore.setAbRepeat(2)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        abLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.abState != "off") Color(0xFF1A1430) else MystifyPalette.TextPrimary.copy(alpha = 0.85f),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(if (selected) Color.White.copy(alpha = 0.9f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color(0xFF14131E) else MystifyPalette.TextPrimary.copy(alpha = 0.8f),
        )
    }
}

@Composable
private fun LyricsView(
    lyrics: LyricsResult?,
    loading: Boolean,
    positionMs: Long,
    onSeekLine: (Long) -> Unit,
) {
    when {
        loading -> CircularProgressIndicator(color = MystifyPalette.Lavender)
        lyrics == null || !lyrics.ok || lyrics.lines.isEmpty() -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Lyrics, null, tint = MystifyPalette.TextSecondary, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    lyrics?.error?.ifEmpty { "Lyrics not found" } ?: "Lyrics not found",
                    color = MystifyPalette.TextSecondary,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        else -> {
            val synced = lyrics.syncType != "UNSYNCED"
            val activeIndex = remember(lyrics, positionMs, synced) {
                if (!synced) -1
                else {
                    var idx = -1
                    for (i in lyrics.lines.indices) {
                        if (lyrics.lines[i].startMs <= positionMs + 80L) idx = i else break
                    }
                    idx
                }
            }
            val listState = rememberLazyListState()
            LaunchedEffect(activeIndex) {
                if (activeIndex >= 0) {
                    val target = (activeIndex - 2).coerceAtLeast(0)
                    listState.animateScrollToItem(target)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .glassSurface(corner = 24.dp, fill = Color.Black.copy(alpha = 0.16f)),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                itemsIndexed(lyrics.lines) { idx, line ->
                    val isCurrent = idx == activeIndex
                    val isPast = synced && activeIndex >= 0 && idx < activeIndex

                    val annotated = remember(line, isCurrent, positionMs) {
                        if (isCurrent && line.syllables.isNotEmpty()) {
                            buildAnnotatedString {
                                append(line.words)
                                addStyle(SpanStyle(color = Color.White.copy(alpha = 0.45f)), 0, line.words.length)
                                for (sIdx in line.syllables.indices) {
                                    val syl = line.syllables[sIdx]
                                    if (syl.startMs <= positionMs + 60L) {
                                        val start = syl.startChar.coerceIn(0, line.words.length)
                                        val end = if (sIdx + 1 < line.syllables.size) {
                                            line.syllables[sIdx + 1].startChar.coerceIn(start, line.words.length)
                                        } else line.words.length
                                        addStyle(SpanStyle(color = Color.White), start, end)
                                    }
                                }
                            }
                        } else {
                            buildAnnotatedString { append(line.words) }
                        }
                    }

                    val textColor = when {
                        !synced -> Color.White.copy(alpha = 0.9f)
                        isCurrent -> Color.White
                        isPast -> Color.White.copy(alpha = 0.62f)
                        else -> Color.White.copy(alpha = 0.30f)
                    }

                    Text(
                        text = annotated,
                        fontSize = if (isCurrent) 25.sp else 22.sp,
                        lineHeight = if (isCurrent) 32.sp else 29.sp,
                        fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Bold,
                        color = textColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = synced) { onSeekLine(line.startMs) }
                            .padding(vertical = 2.dp),
                    )
                }
                if (lyrics.provider.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Source: ${lyrics.provider}",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.35f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueView(
    queue: QueueResult?,
    onPlay: (Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    if (queue == null) {
        CircularProgressIndicator(color = MystifyPalette.Lavender)
        return
    }
    if (queue.items.isEmpty()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = MystifyPalette.TextSecondary, modifier = Modifier.size(44.dp))
            Spacer(Modifier.height(10.dp))
            Text("Queue is empty", color = MystifyPalette.TextSecondary, fontSize = 15.sp)
        }
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .glassSurface(corner = 24.dp, fill = Color.Black.copy(alpha = 0.16f)),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (queue.contextLabel.isNotEmpty()) {
            item {
                Text(
                    "Next from: ${queue.contextLabel}",
                    fontSize = 12.sp,
                    color = MystifyPalette.TextSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        itemsIndexed(queue.items) { idx, item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (item.source == "queue") MystifyPalette.Lavender.copy(alpha = 0.10f) else Color.Transparent)
                    .clickable { onPlay(idx) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MystifyPalette.GlassFillStrong),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.artUrl.isNotEmpty()) {
                        AsyncImage(
                            model = item.artUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(Icons.Filled.MusicNote, null, tint = MystifyPalette.TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MystifyPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        buildString {
                            if (item.source == "queue") append("Queued • ")
                            append(item.artist)
                        },
                        fontSize = 12.sp,
                        color = if (item.source == "queue") MystifyPalette.Lavender else MystifyPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onRemove(idx) }) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Remove",
                        tint = MystifyPalette.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
