package top.yogiczy.mytv.tv.ui.screens.settings.components

import top.yogiczy.mytv.tv.ui.material.LocalTvSounds
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.unit.sp
import top.yogiczy.mytv.tv.ui.theme.tvFocusLift
import top.yogiczy.mytv.tv.ui.theme.TvRowShape
import top.yogiczy.mytv.tv.ui.theme.tvListColors
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Switch
import androidx.tv.material3.SwitchDefaults
import androidx.tv.material3.Text
import top.yogiczy.mytv.tv.ui.material.LocalPopupManager
import top.yogiczy.mytv.tv.ui.material.SimplePopup
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents

@Composable
internal fun SettingsSwitch(checked: Boolean) {
    // The row owns focus and input. Keep the thumb position and spoken state independent of colour.
    Switch(
        checked = checked,
        onCheckedChange = null,
        modifier = Modifier.semantics { stateDescription = if (checked) "開啟" else "關閉" },
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = Color(0xFF15834E),
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = Color(0xFFCF3A49),
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

@Composable
fun SettingsListItem(
    modifier: Modifier = Modifier,
    headlineContent: String,
    supportingContent: String? = null,
    trailingContent: @Composable () -> Unit = {},
    trailingIcon: ImageVector? = null,
    onSelected: (() -> Unit)? = null,
    onLongSelected: () -> Unit = {},
    locK: Boolean = false,
    remoteConfig: Boolean = false,
) {
    val input = LocalInputModeManager.current
    val sounds = LocalTvSounds.current
    val popupManager = LocalPopupManager.current
    val focusRequester = remember { FocusRequester() }
    val itemShape = TvRowShape

    var showPush by remember { mutableStateOf(false) }

    val activate: () -> Unit = {
        if (onSelected != null) onSelected()
        else if (remoteConfig) {
            popupManager.push(focusRequester, true)
            showPush = true
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            selected = false,
            onClick = {
                if (input.inputMode == InputMode.Touch) sounds?.confirm()
                activate()
            },
            shape = ListItemDefaults.shape(shape = itemShape),
            colors = tvListColors(),
            scale = ListItemDefaults.scale(focusedScale = 1f, pressedScale = 1f),
            headlineContent = {
                Text(
                    text = headlineContent,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    trailingContent()
                    trailingIcon?.let {
                        Icon(it, contentDescription = null, modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.primary)
                    }

                    if (locK) {
                        Icon(
                            Icons.Default.Lock,
                            tint = androidx.compose.ui.graphics.Color(0xFFFFC16C),
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                    }

                    if (remoteConfig) {
                        Icon(
                            Icons.AutoMirrored.Default.OpenInNew,
                            tint = MaterialTheme.colorScheme.primary,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            },
            supportingContent = supportingContent?.let { detail ->
                @Composable {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.90f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .tvFocusLift(amount = 0f)
                .focusRequester(focusRequester)
                .handleKeyEvents(
                    onSelect = activate,
                    onLongSelect = { onLongSelected() },
                ),
        )

    }

    SimplePopup(
        visibleProvider = { showPush },
        onDismissRequest = { showPush = false },
    ) {
        SettingsCategoryPush()
    }
}

@Composable
fun SettingsListItem(
    modifier: Modifier = Modifier,
    headlineContent: String,
    supportingContent: String? = null,
    trailingContent: String,
    trailingIcon: ImageVector? = null,
    onSelected: () -> Unit = {},
    onLongSelected: () -> Unit = {},
    locK: Boolean = false,
    remoteConfig: Boolean = false,
) {
    SettingsListItem(
        modifier = modifier,
        headlineContent = headlineContent,
        supportingContent = supportingContent,
        trailingContent = {
            Text(
                text = trailingContent,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                color = androidx.tv.material3.LocalContentColor.current,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingIcon = trailingIcon,
        onSelected = onSelected,
        onLongSelected = onLongSelected,
        locK = locK,
        remoteConfig = remoteConfig,
    )
}

@Preview
@Composable
private fun SettingsListItemPreview() {
    MyTVTheme {
        SettingsListItem(
            headlineContent = "關於",
            supportingContent = "版本號",
            trailingContent = "1.0.0",
            trailingIcon = Icons.Default.Circle,
            remoteConfig = true,
            locK = true,
        )
    }
}
