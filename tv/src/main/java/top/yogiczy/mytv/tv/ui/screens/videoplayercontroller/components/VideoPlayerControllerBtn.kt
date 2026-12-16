package top.yogiczy.mytv.tv.ui.screens.videoplayercontroller.components

import androidx.tv.material3.Border
import androidx.tv.material3.IconButtonDefaults
import top.yogiczy.mytv.tv.ui.theme.TvFocus
import top.yogiczy.mytv.tv.ui.theme.TvText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents

@Composable
fun VideoPlayerControllerBtn(
    modifier: Modifier = Modifier,
    onSelect: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    IconButton(
        border = IconButtonDefaults.border(focusedBorder = Border.None, pressedBorder = Border.None),
        colors = IconButtonDefaults.colors(focusedContainerColor = TvFocus, focusedContentColor = TvText),
        modifier = modifier
            .handleKeyEvents(onSelect = onSelect),
        onClick = onSelect,
    ) {
        content()
    }
}

@Composable
fun VideoPlayerControllerBtn(
    modifier: Modifier = Modifier,
    imageVector: ImageVector,
    label: String,
    onSelect: () -> Unit = {},
) {
    VideoPlayerControllerBtn(
        modifier = modifier,
        onSelect = onSelect,
        content = { Icon(imageVector = imageVector, contentDescription = label) },
    )
}