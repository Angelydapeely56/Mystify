package com.mystify.android.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mystify.android.R
import com.mystify.android.domain.model.LyricLine
import com.mystify.android.domain.model.Lyrics
import com.mystify.android.domain.model.LyricsSyncType
import com.mystify.android.domain.model.Track
import com.mystify.android.ui.components.ErrorState
import com.mystify.android.ui.components.LoadingState
import com.mystify.android.ui.components.MystifyBackdrop
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifySpacing

@Composable
fun LyricsScreen(
    track: Track?,
    lyrics: Lyrics?,
    positionMs: Long,
    offsetMs: Long,
    isLoading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSeek: (Long) -> Unit,
    onAdjustOffset: (Long) -> Unit
) {
    val colors = LocalMystifyColors.current
    val effectiveMs = positionMs + offsetMs
    val listState = rememberLazyListState()

    val activeIndex = if (lyrics != null && lyrics.syncType != LyricsSyncType.UNSYNCED) {
        lyrics.lines.indexOfLast { it.startMs <= effectiveMs }.coerceAtLeast(0)
    } else -1

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }

    MystifyBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = colors.textPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.name ?: "Lyrics",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (track != null) {
                        Text(
                            text = buildString {
                                append(track.artistLine)
                                lyrics?.provider?.let { append(" · $it") }
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colors.bgRaised,
                    modifier = Modifier.padding(end = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onAdjustOffset(-250L) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Delay lyrics", tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = "${if (offsetMs >= 0) "+" else ""}${offsetMs}ms",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.textSecondary
                        )
                        IconButton(
                            onClick = { onAdjustOffset(250L) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Advance lyrics", tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            when {
                isLoading && lyrics == null -> LoadingState()
                error != null && lyrics == null -> ErrorState(message = error, onRetry = onRetry)
                lyrics == null || lyrics.lines.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No lyrics found for this song yet.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textSecondary
                        )
                    }
                }
                else -> {
                    val direction = if (lyrics.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = MystifySpacing.ScreenPadding,
                                end = MystifySpacing.ScreenPadding,
                                top = 24.dp,
                                bottom = 120.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            itemsIndexed(lyrics.lines, key = { idx, _ -> idx }) { index, line ->
                                LyricRow(
                                    line = line,
                                    isActive = index == activeIndex,
                                    isPast = activeIndex >= 0 && index < activeIndex,
                                    effectiveMs = effectiveMs,
                                    isWordSynced = lyrics.syncType == LyricsSyncType.WORD_SYNCED,
                                    onClick = {
                                        if (lyrics.syncType != LyricsSyncType.UNSYNCED) {
                                            onSeek((line.startMs - offsetMs).coerceAtLeast(0L))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricRow(
    line: LyricLine,
    isActive: Boolean,
    isPast: Boolean,
    effectiveMs: Long,
    isWordSynced: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalMystifyColors.current
    val baseColor by animateColorAsState(
        targetValue = when {
            isActive -> colors.textPrimary
            isPast -> colors.textSecondary.copy(alpha = 0.55f)
            else -> colors.textSecondary.copy(alpha = 0.85f)
        },
        label = "lyric_color"
    )

    val text = if (isWordSynced && isActive && line.syllables.isNotEmpty()) {
        buildAnnotatedString {
            append(line.text)
            line.syllables.forEachIndexed { idx, syl ->
                val endIndex = line.syllables.getOrNull(idx + 1)?.startCharIndex ?: line.text.length
                val safeStart = syl.startCharIndex.coerceIn(0, line.text.length)
                val safeEnd = endIndex.coerceIn(safeStart, line.text.length)
                val sung = effectiveMs >= syl.startMs
                addStyle(
                    style = SpanStyle(
                        color = if (sung) colors.accent else colors.textPrimary.copy(alpha = 0.45f)
                    ),
                    start = safeStart,
                    end = safeEnd
                )
            }
        }
    } else {
        buildAnnotatedString { append(line.text) }
    }

    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium.copy(
            fontSize = if (isActive) 26.sp else 22.sp,
            lineHeight = if (isActive) 34.sp else 30.sp,
            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold
        ),
        color = baseColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 6.dp)
    )
}
