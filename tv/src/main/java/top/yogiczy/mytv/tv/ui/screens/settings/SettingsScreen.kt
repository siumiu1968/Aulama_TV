package top.yogiczy.mytv.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import top.yogiczy.mytv.tv.ui.theme.tvPanel
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList
import top.yogiczy.mytv.tv.ui.screens.settings.components.SettingsCategoryContent
import top.yogiczy.mytv.tv.ui.screens.settings.components.SettingsCategoryList
import top.yogiczy.mytv.tv.ui.utils.captureBackKey

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    channelGroupListProvider: () -> ChannelGroupList = { ChannelGroupList() },
    onClose: () -> Unit = {},
    settingsViewModel: SettingsViewModel = viewModel(),
) {
    var currentCategory by remember { mutableStateOf(SettingsCategories.entries.first()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            settingsViewModel.refresh()
        }
    }

    Box(
        modifier = modifier
            .captureBackKey { onClose() }
            .pointerInput(Unit) { detectTapGestures { } }
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().tvPanel(settings = true),
        ) {
            Column(
                modifier = Modifier.width(218.dp).fillMaxHeight()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("設定", style = MaterialTheme.typography.headlineMedium)
                }
                SettingsCategoryList(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    currentCategoryProvider = { currentCategory },
                    onCategorySelected = { currentCategory = it },
                )
            }
            Box(
                Modifier.padding(vertical = 28.dp).fillMaxHeight().width(1.dp)
                    .background(Brush.verticalGradient(
                        listOf(Color(0x18E2F7FF), Color(0x55E2F7FF), Color(0x18E2F7FF))
                    )),
            )
            Box(
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            ) {
                SettingsCategoryContent(
                    modifier = Modifier.fillMaxSize(),
                    currentCategoryProvider = { currentCategory },
                    channelGroupListProvider = channelGroupListProvider,
                )
            }
        }
    }
}
