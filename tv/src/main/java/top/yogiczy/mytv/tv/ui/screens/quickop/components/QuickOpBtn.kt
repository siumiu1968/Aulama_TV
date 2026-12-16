package top.yogiczy.mytv.tv.ui.screens.quickop.components

import top.yogiczy.mytv.tv.ui.material.TvAction
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents

@Composable
fun QuickOpBtn(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    title: String,
    onSelect: () -> Unit = {},
    onLongSelect: () -> Unit = {},
) {
    TvAction(
        text = title,
        icon = icon,
        centerIconWithText = true,
        background = androidx.compose.ui.graphics.Color.Transparent,
        modifier = modifier.handleKeyEvents(onSelect = onSelect, onLongSelect = onLongSelect),
        onClick = onSelect,
    )
}

@Preview
@Composable
private fun QuickOpBtnPreview() {
    MyTVTheme {
        QuickOpBtn(
            icon = androidx.compose.material.icons.Icons.Default.Settings,
            title = "設定",
        )
    }
}
