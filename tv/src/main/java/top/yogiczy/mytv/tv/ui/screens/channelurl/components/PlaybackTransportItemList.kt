package top.yogiczy.mytv.tv.ui.screens.channelurl.components

import androidx.compose.foundation.layout.Box
import top.yogiczy.mytv.tv.ui.theme.tvFocusLift
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import top.yogiczy.mytv.tv.account.AulamaPlaybackPolicy
import top.yogiczy.mytv.tv.ui.utils.saveRequestFocus

private data class PlaybackTransportOption(
    val id: String,
    val title: String,
    val detail: String,
)

private val playbackTransportOptions = listOf(
    PlaybackTransportOption(
        AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID,
        "直連",
        "預設直接連接，唔會自動使用中轉",
    ),
    PlaybackTransportOption("auto", "自動", "優先最近穩播組合，失敗再試直連及其他中轉"),
    PlaybackTransportOption("hk_relay", "香港", "優先香港，其他地區及直連作後備"),
    PlaybackTransportOption("jp_relay", "日本", "優先日本，其他地區及直連作後備"),
    PlaybackTransportOption("sg_relay", "新加坡", "優先新加坡，其他地區及直連作後備"),
)

@Composable
fun PlaybackTransportItemList(
    modifier: Modifier = Modifier,
    selectedIdProvider: () -> String = { AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID },
    actualTransportLabelProvider: () -> String = { "直接連線" },
    sourceEntryFocusRequester: FocusRequester? = null,
    onSelected: (String) -> Unit = {},
    onUserAction: () -> Unit = {},
) {
    val selectedId = selectedIdProvider()
    val selectedOption = playbackTransportOptions.firstOrNull { it.id == selectedId }
        ?: playbackTransportOptions.first()
    val optionShape = RoundedCornerShape(50)

    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            playbackTransportOptions.forEach { option ->
                val selected = option.id == selectedOption.id
                val focusRequester = remember(option.id) { FocusRequester() }

                LaunchedEffect(selected) {
                    if (selected) focusRequester.saveRequestFocus()
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp).tvFocusLift(shape = optionShape)
                        .focusRequester(focusRequester)
                        .focusProperties {
                            sourceEntryFocusRequester?.let { down = it }
                        },
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (selected) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.48f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f)
                        },
                        contentColor = if (selected) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        focusedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .18f),
                        focusedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        pressedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        pressedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    shape = ClickableSurfaceDefaults.shape(optionShape),
                    onClick = {
                        onUserAction()
                        onSelected(option.id)
                    },
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(11.dp),
                            )
                        }
                        Text(
                            text = option.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.20f),
                    shape = optionShape,
                )
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "實際連線",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary,
            )
            Text(
                text = actualTransportLabelProvider() + " · " + selectedOption.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
