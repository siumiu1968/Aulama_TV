package top.yogiczy.mytv.tv.ui.screens.agreement

import top.yogiczy.mytv.tv.ui.material.TvAction
import top.yogiczy.mytv.tv.ui.material.AulamaBrandLogo
import top.yogiczy.mytv.tv.ui.theme.tvPanel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import top.yogiczy.mytv.tv.ui.material.TvLazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.yogiczy.mytv.tv.ui.rememberChildPadding
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids
import top.yogiczy.mytv.tv.ui.utils.customBackground
import top.yogiczy.mytv.tv.ui.utils.focusOnLaunched
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents

@Composable
fun AgreementScreen(
    modifier: Modifier = Modifier,
    onAgreeAndLogin: () -> Unit = {},
    onAgreeAsGuest: () -> Unit = {},
    onDisagree: () -> Unit = {},
    onDisableUiFocusOptimize: () -> Unit = {},
) {
    val childPadding = rememberChildPadding()

    Row(
        modifier = modifier.fillMaxSize().customBackground().padding(childPadding.paddingValues),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        AulamaBrandLogo(modifier = Modifier.width(204.dp))
        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium) {
            TvLazyColumn(
                modifier = Modifier.weight(1f).tvPanel().padding(horizontal = 24.dp),
                contentPadding = PaddingValues(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Text("使用須知", style = MaterialTheme.typography.headlineMedium) }
                val messages = listOf(
                    "本軟件為開源軟件，僅供學習交流使用，禁止用於任何商業用途。",
                    "本軟件不提供任何直播內容，所有直播內容均來自網絡。",
                    "本軟件完全基於您個人意願使用，您應該對自己的使用行為和所有結果承擔全部責任。",
                    "如果本軟件存在侵犯您的合法權益的情況，請及時與作者聯繫，作者將會及時刪除有關內容。",
                    "Aulama ID 登入屬自選功能，不登入仍可使用基本播放功能。",
                    "如您繼續使用本軟件即代表您已完全理解並同意上述內容。",
                )

                items(messages) { Text(it) }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        TvAction(
                            modifier = Modifier
                                .focusOnLaunched()
                                .handleKeyEvents(onSelect = onAgreeAndLogin),
                            onClick = {
                                onDisableUiFocusOptimize()
                                onAgreeAndLogin()
                            },
                            text = "同意並登入",
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        TvAction(
                            modifier = Modifier
                                .handleKeyEvents(onSelect = onAgreeAsGuest),
                            onClick = {
                                onDisableUiFocusOptimize()
                                onAgreeAsGuest()
                            },
                            text = "同意並以訪客使用",
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        TvAction(
                            modifier = Modifier
                                .handleKeyEvents(onSelect = onDisagree),
                            onClick = onDisagree,
                            text = "退出應用",
                        )
                    }
                }
            }
        }
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun AgreementScreenPreview() {
    MyTVTheme {
        AgreementScreen()
        PreviewWithLayoutGrids { }
    }
}
