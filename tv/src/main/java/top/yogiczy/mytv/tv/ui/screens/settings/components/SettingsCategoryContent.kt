package top.yogiczy.mytv.tv.ui.screens.settings.components

import top.yogiczy.mytv.tv.ui.theme.tvReveal
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList
import top.yogiczy.mytv.tv.R
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsCategories

@Composable
fun SettingsCategoryContent(
    modifier: Modifier = Modifier,
    currentCategoryProvider: () -> SettingsCategories = { SettingsCategories.entries.first() },
    channelGroupListProvider: () -> ChannelGroupList = { ChannelGroupList() },
) {
    val currentCategory = currentCategoryProvider()

    Column(
        modifier = modifier.fillMaxSize().tvReveal(currentCategory, stationary = true),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (currentCategory == SettingsCategories.ACCOUNT) {
                Image(
                    painter = painterResource(R.drawable.aulama_id_logo),
                    contentDescription = "Aulama ID",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .width(166.dp)
                        .height(35.dp),
                )
            } else {
                Text(
                    text = currentCategory.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }

        val contentModifier = Modifier
            .weight(1f)
            .fillMaxWidth()

        when (currentCategory) {
            SettingsCategories.ABOUT -> SettingsCategoryAbout(contentModifier)
            SettingsCategories.ACCOUNT -> SettingsCategoryAccount(contentModifier)
            SettingsCategories.APP -> SettingsCategoryApp(contentModifier)
            SettingsCategories.IPTV -> SettingsCategoryIptv(
                modifier = contentModifier,
                channelGroupListProvider = channelGroupListProvider,
            )

            SettingsCategories.EPG -> SettingsCategoryEpg(contentModifier)
            SettingsCategories.UI -> SettingsCategoryUI(contentModifier)
            SettingsCategories.UPDATE -> SettingsCategoryUpdate(contentModifier)
            SettingsCategories.VIDEO_PLAYER -> SettingsCategoryVideoPlayer(contentModifier)
        }
    }
}
