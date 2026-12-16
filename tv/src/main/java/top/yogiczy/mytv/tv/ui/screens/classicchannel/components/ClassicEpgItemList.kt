package top.yogiczy.mytv.tv.ui.screens.classicchannel.components

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.tv.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import kotlinx.collections.immutable.toPersistentList
import top.yogiczy.mytv.core.data.entities.epg.Epg
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeList
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeReserveList
import top.yogiczy.mytv.tv.ui.screens.epg.components.EpgDayItemList
import top.yogiczy.mytv.tv.ui.screens.epg.components.EpgProgrammeItemList
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun ClassicEpgItemList(
    modifier: Modifier = Modifier,
    programmeListModifier: Modifier = Modifier,
    epgProvider: () -> Epg? = { null },
    epgProgrammeReserveListProvider: () -> EpgProgrammeReserveList = { EpgProgrammeReserveList() },
    supportPlaybackProvider: () -> Boolean = { false },
    currentPlaybackEpgProgrammeProvider: () -> EpgProgramme? = { null },
    onEpgProgrammePlayback: (EpgProgramme) -> Unit = {},
    onEpgProgrammeReserve: (EpgProgramme) -> Unit = {},
    onUserAction: () -> Unit = {},
) {
    val epg = epgProvider()
    if (epg == null || epg.programmeList.isEmpty()) {
        Box(modifier.then(programmeListModifier).fillMaxHeight().background(Color.Black.copy(alpha = 0.07f)),
            contentAlignment = Alignment.Center) {
            Text("暫時未有節目表", style = MaterialTheme.typography.titleMedium)
        }
        return
    }
    val dateFormat = remember {
        SimpleDateFormat("E MM-dd", Locale.TRADITIONAL_CHINESE).apply {
            timeZone = TimeZone.getTimeZone("Asia/Hong_Kong")
        }
    }
    val programDayGroup = remember(epg.programmeList) {
        epg.programmeList.groupBy { dateFormat.format(it.startAt) }
    }
    var currentDay by remember { mutableStateOf(dateFormat.format(System.currentTimeMillis())) }

    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(Color.Black.copy(alpha = 0.07f))
            .padding(horizontal = 12.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        EpgProgrammeItemList(
            modifier = programmeListModifier,
            epgProgrammeListProvider = {
                EpgProgrammeList(programDayGroup.getOrElse(currentDay) { listOf(EpgProgramme.EMPTY) })
            },
            epgProgrammeReserveListProvider = epgProgrammeReserveListProvider,
            supportPlaybackProvider = supportPlaybackProvider,
            currentPlaybackProvider = currentPlaybackEpgProgrammeProvider,
            onPlayback = onEpgProgrammePlayback,
            onReserve = onEpgProgrammeReserve,
            focusOnLive = false,
            onUserAction = onUserAction,
        )

        if (programDayGroup.size > 1) {
            EpgDayItemList(
                modifier = Modifier.width(96.dp),
                dayListProvider = { programDayGroup.keys.toPersistentList() },
                currentDayProvider = { currentDay },
                onDaySelected = { currentDay = it },
                onUserAction = onUserAction,
            )
        }
    }
}
