package top.yogiczy.mytv.tv.ui.material

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import top.yogiczy.mytv.tv.R
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme

private const val AULAMA_TV_LOGO_ASPECT_RATIO = 1444f / 605f

@Composable
fun AulamaBrandLogo(
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(R.drawable.aulama_tv_logo),
        contentDescription = "Aulama TV",
        modifier = modifier.aspectRatio(AULAMA_TV_LOGO_ASPECT_RATIO),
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
