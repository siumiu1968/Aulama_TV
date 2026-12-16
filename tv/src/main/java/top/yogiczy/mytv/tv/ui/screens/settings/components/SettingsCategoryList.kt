package top.yogiczy.mytv.tv.ui.screens.settings.components

import top.yogiczy.mytv.tv.ui.material.LocalTvSounds
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp
import top.yogiczy.mytv.tv.ui.theme.TvLive
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import top.yogiczy.mytv.tv.ui.theme.TvRowShape
import top.yogiczy.mytv.tv.ui.theme.tvFocusLift
import androidx.compose.ui.text.style.TextAlign
import top.yogiczy.mytv.tv.ui.theme.tvListColors
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import top.yogiczy.mytv.tv.ui.material.TvLazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.yogiczy.mytv.tv.ui.screens.settings.LocalSettings
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsCategories
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.utils.focusOnLaunchedSaveable
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents
import top.yogiczy.mytv.tv.ui.utils.ifElse
import top.yogiczy.mytv.tv.ui.utils.saveFocusRestorer

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsCategoryList(
    modifier: Modifier = Modifier,
    currentCategoryProvider: () -> SettingsCategories = { SettingsCategories.entries.first() },
    onCategorySelected: (SettingsCategories) -> Unit = {},
) {
    TvLazyColumn(
        lightweightEdges = true,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier.ifElse(
            LocalSettings.current.uiFocusOptimize,
            Modifier.saveFocusRestorer(),
        ),
    ) {
        itemsIndexed(SettingsCategories.entries) { index, category ->
            val isSelected by remember { derivedStateOf { currentCategoryProvider() == category } }

            SettingsCategoryItem(
                modifier = Modifier.ifElse(index == 0, Modifier.focusOnLaunchedSaveable()),
                icon = category.icon,
                tint = category.tint,
                title = category.title,
                isSelectedProvider = { isSelected },
                onCategorySelected = { onCategorySelected(category) },
            )
        }
    }
}

@Composable
private fun SettingsCategoryItem(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    title: String,
    tint: Color = SettingsCategories.ABOUT.tint,
    isSelectedProvider: () -> Boolean = { false },
    onCategorySelected: () -> Unit = {},
) {
    val input = LocalInputModeManager.current
    val sounds = LocalTvSounds.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    val itemShape = TvRowShape

    ListItem(
        shape = ListItemDefaults.shape(
            shape = itemShape,
        ),
        colors = tvListColors(),
        scale = ListItemDefaults.scale(focusedScale = 1f, pressedScale = 1f),
        selected = false,
        onClick = {
            if (input.inputMode == InputMode.Touch) sounds?.confirm()
            onCategorySelected()
        },
        headlineContent = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Icon(
                    icon, null,
                    modifier = Modifier.align(Alignment.CenterStart).size(22.dp),
                    tint = if (isFocused) Color.White else tint,
                )
                Text(
                    text = title,
                    modifier = Modifier.padding(horizontal = 24.dp),
                    color = if (isSelectedProvider() && !isFocused) TvLive else Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        },
        modifier = modifier
            .heightIn(min = 48.dp).tvFocusLift(amount = 0f)
            .focusRequester(focusRequester)
            .onFocusChanged {
                isFocused = it.isFocused || it.hasFocus
                if (isFocused) onCategorySelected()
            }
            .handleKeyEvents(
                isFocused = { isFocused },
                focusRequester = focusRequester,
                onSelect = { focusManager.moveFocus(FocusDirection.Right) },
            ),
    )
}

@Preview
@Composable
private fun SettingsCategoryItemPreview() {
    MyTVTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SettingsCategoryItem(
                icon = SettingsCategories.ABOUT.icon,
                title = SettingsCategories.ABOUT.title,
            )

            SettingsCategoryItem(
                icon = SettingsCategories.ABOUT.icon,
                title = SettingsCategories.ABOUT.title,
                isSelectedProvider = { true },
            )
        }
    }
}

@Preview
@Composable
private fun SettingsCategoryListPreview() {
    MyTVTheme {
        SettingsCategoryList()
    }
}
