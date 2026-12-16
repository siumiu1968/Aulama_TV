package top.yogiczy.mytv.tv.ui.material

import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import top.yogiczy.mytv.tv.ui.theme.TvFocus
import top.yogiczy.mytv.tv.ui.theme.TvLive
import top.yogiczy.mytv.tv.ui.theme.TvText
import top.yogiczy.mytv.tv.ui.theme.tvFocusLift

@Composable
fun TvAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    background: Color = TvLive.copy(alpha = 0.15f),
    centerIconWithText: Boolean = false,
    stationary: Boolean = false,
) {
    val input = LocalInputModeManager.current
    val sounds = LocalTvSounds.current
    Surface(
        modifier = if (stationary) modifier.tvFocusLift(0f, RoundedCornerShape(50))
            else modifier.width(IntrinsicSize.Max).tvFocusLift(0.025f, RoundedCornerShape(50)),
        onClick = {
            if (input.inputMode == InputMode.Touch) sounds?.confirm()
            onClick()
        },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = background,
            contentColor = TvText,
            focusedContainerColor = TvFocus.copy(alpha = .18f),
            focusedContentColor = TvText,
            pressedContainerColor = TvFocus,
            pressedContentColor = TvText,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = if (stationary) 1f else 0.96f),
    ) {
        val bounds = Modifier.fillMaxWidth().height(44.dp)
        if (centerIconWithText && icon != null) {
            // Keep the original 62 dp around the label, split evenly around the icon + text.
            Row(
                modifier = bounds.padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.size(18.dp))
                Text(
                    text,
                    style = MaterialTheme.typography.titleMedium.copy(
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Box(bounds, contentAlignment = Alignment.Center) {
                if (icon != null) {
                    Icon(icon, null, Modifier.align(Alignment.CenterStart).padding(start = 10.dp).size(18.dp))
                }
                Text(
                    text,
                    modifier = Modifier.padding(horizontal = if (icon == null) 20.dp else 31.dp),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
