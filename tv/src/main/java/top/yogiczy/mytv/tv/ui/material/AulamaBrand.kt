package top.yogiczy.mytv.tv.ui.material

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yogiczy.mytv.tv.R
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme

private const val AULAMA_TV_LOGO_ASPECT_RATIO = 1444f / 605f

@Composable
fun AulamaBrandLogo(
    modifier: Modifier = Modifier,
    width: Dp = 96.dp,
) {
    Image(
        painter = painterResource(
            if (width <= 96.dp) R.drawable.aulama_tv_logo_compact else R.drawable.aulama_tv_logo,
        ),
        contentDescription = "Aulama TV",
        modifier = modifier.width(width).aspectRatio(AULAMA_TV_LOGO_ASPECT_RATIO),
        contentScale = ContentScale.Fit,
    )
}

@Composable
fun AulamaBrandSplash(
    modifier: Modifier = Modifier,
    onWritten: () -> Unit = {},
) {
    LoadingAurora(modifier, onWritten = onWritten, status = "Aulama TV")
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun AulamaBrandSplashPreview() {
    MyTVTheme { AulamaBrandSplash() }
}
