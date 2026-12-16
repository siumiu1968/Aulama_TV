package top.yogiczy.mytv.tv.ui.screens.epg.components

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import top.yogiczy.mytv.tv.ui.theme.TvRowShape
import top.yogiczy.mytv.tv.ui.theme.tvFocusLift
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusable
import top.yogiczy.mytv.tv.ui.theme.tvListColors
import top.yogiczy.mytv.tv.ui.theme.TvText
import top.yogiczy.mytv.tv.ui.theme.TvProgress
import top.yogiczy.mytv.tv.ui.theme.TvLive
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme.Companion.progress
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.utils.focusOnLaunchedSaveable
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents
import top.yogiczy.mytv.tv.ui.utils.ifElse
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun EpgProgrammeItem(
    modifier: Modifier = Modifier,
    epgProgrammeProvider: () -> EpgProgramme = { EpgProgramme() },
    supportPlaybackProvider: () -> Boolean = { false },
    isPlaybackProvider: () -> Boolean = { false },
    currentTimeProvider: () -> Long = { System.currentTimeMillis() },
    hasReservedProvider: () -> Boolean = { false },
    onPlayback: () -> Unit = {},
    onReserve: () -> Unit = {},
    focusOnLive: Boolean = true,
) {
    val programme = epgProgrammeProvider()
    if (programme == EpgProgramme.EMPTY) {
        Text("暫時未有節目表", modifier = modifier.padding(16.dp).focusable(),
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val timeFormat = remember {
        SimpleDateFormat("HH:mm", Locale.TRADITIONAL_CHINESE).apply {
            timeZone = TimeZone.getTimeZone("Asia/Hong_Kong")
        }
    }
    val currentTime = currentTimeProvider()
    val isLive = currentTime in programme.startAt..<programme.endAt
    val isPlayback = isPlaybackProvider()
    val liveProgress = if (isLive) programme.progress(currentTime).coerceIn(0f, 1f) else 0f

    var isFocused by remember { mutableStateOf(false) }

    val itemShape = TvRowShape
    val activate: () -> Unit = {
        if (programme.endAt < currentTime && supportPlaybackProvider()) onPlayback()
        else if (programme.startAt > currentTime) onReserve()
    }
    Box(modifier = Modifier.heightIn(min = 68.dp).tvFocusLift(0.016f).clip(itemShape)) {
        ListItem(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .ifElse(isLive && focusOnLive, Modifier.focusOnLaunchedSaveable())
                .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                .handleKeyEvents(onSelect = activate),
            shape = ListItemDefaults.shape(shape = itemShape),
            colors = tvListColors(),
            scale = ListItemDefaults.scale(focusedScale = 1f),
            selected = isPlayback || isLive,
            onClick = activate,
            leadingContent = {
                Column(
                    modifier = Modifier.width(50.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(timeFormat.format(programme.startAt), style = MaterialTheme.typography.titleSmall)
                    Text(timeFormat.format(programme.endAt), style = MaterialTheme.typography.bodySmall)
                }
            },
            headlineContent = {
                Text(
                    text = programme.title.ifBlank { "未命名節目" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = {
                ProgrammeStatus(
                    isLive = isLive,
                    isPlayback = isPlayback,
                    isPast = programme.endAt < currentTime,
                    supportsPlayback = supportPlaybackProvider(),
                    hasReserved = hasReservedProvider(),
                    isFocused = isFocused,
                )
            },
        )

        if (isLive) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 14.dp, vertical = 3.dp)
                    .fillMaxWidth(liveProgress)
                    .height(2.dp)
                    .background(if (isFocused) TvText else TvProgress, CircleShape),
            )
        }
    }
}

@Composable
private fun ProgrammeStatus(
    isLive: Boolean,
    isPlayback: Boolean,
    isPast: Boolean,
    supportsPlayback: Boolean,
    hasReserved: Boolean,
    isFocused: Boolean,
) {
    val statusColor = if (isFocused) TvText else when {
        isLive -> TvLive
        isPlayback -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = Modifier.width(56.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Text(
            text = when {
                isPlayback && isLive -> "直播中"
                isPlayback -> "回放中"
                isLive -> "直播中"
                isPast && supportsPlayback -> "可回放"
                !isPast && hasReserved -> "已預約"
                !isPast -> "可預約"
                else -> "已結束"
            },
            style = MaterialTheme.typography.labelMedium,
            color = statusColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

    }
}

@Preview
@Composable
private fun EpgProgrammeItemPreview() {
    MyTVTheme {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            EpgProgrammeItem(
                epgProgrammeProvider = { EpgProgramme.EXAMPLE },
            )
            EpgProgrammeItem(
                epgProgrammeProvider = {
                    EpgProgramme.EXAMPLE.copy(
                        startAt = System.currentTimeMillis() - 200000,
                        endAt = System.currentTimeMillis() - 100000,
                    )
                },
            )
            EpgProgrammeItem(
                epgProgrammeProvider = {
                    EpgProgramme.EXAMPLE.copy(
                        startAt = System.currentTimeMillis() + 100000,
                        endAt = System.currentTimeMillis() + 200000,
                    )
                },
            )
            EpgProgrammeItem(
                epgProgrammeProvider = {
                    EpgProgramme.EXAMPLE.copy(
                        startAt = System.currentTimeMillis() + 100000,
                        endAt = System.currentTimeMillis() + 200000,
                    )
                },
                hasReservedProvider = { true },
            )
        }
    }
}
