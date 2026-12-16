package top.yogiczy.mytv.tv.ui.screens.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.yogiczy.mytv.tv.account.AulamaAccount
import top.yogiczy.mytv.tv.account.AulamaAccountProfile
import top.yogiczy.mytv.tv.account.AulamaAccountState
import top.yogiczy.mytv.tv.account.AulamaSyncState
import top.yogiczy.mytv.tv.account.AulamaTvSync
import top.yogiczy.mytv.tv.account.AvatarTier
import top.yogiczy.mytv.tv.ui.material.LocalPopupManager
import top.yogiczy.mytv.tv.ui.material.SimplePopup
import top.yogiczy.mytv.tv.ui.material.Snackbar
import top.yogiczy.mytv.tv.ui.screens.account.DevicePairingScreen
import top.yogiczy.mytv.tv.ui.theme.TvQuiet
import top.yogiczy.mytv.tv.ui.theme.TvText

@Composable
fun SettingsCategoryAccount(modifier: Modifier = Modifier) {
    val accountManager = AulamaAccount.manager
    val state by accountManager.state.collectAsState()
    val syncState by AulamaTvSync.state.collectAsState()
    val popupManager = LocalPopupManager.current
    val pairingFocusRequester = remember { FocusRequester() }
    var showPairing by remember { mutableStateOf(false) }

    fun openPairing() {
        if (state !is AulamaAccountState.Pairing &&
            state !is AulamaAccountState.StartingPairing &&
            state !is AulamaAccountState.Restoring
        ) {
            accountManager.startPairing()
        }
        popupManager.push(pairingFocusRequester, true)
        showPairing = true
    }

    SettingsContentList(modifier) { firstFocusRequester ->
        val signedIn = state as? AulamaAccountState.SignedIn
        item {
            IdentityCard(
                profile = signedIn?.profile,
                notice = accountNotice(state),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            )
        }
        if (signedIn == null) {
            item {
                SettingsListItem(
                    modifier = Modifier.focusRequester(firstFocusRequester)
                        .focusRequester(pairingFocusRequester),
                    headlineContent = if (state is AulamaAccountState.Pairing) "繼續配對" else "登入 Aulama ID",
                    supportingContent = "用手機掃碼或輸入配對碼，同步收藏、直播源及優先線路",
                    trailingContent = {
                        Icon(Icons.Default.QrCodeScanner, null, Modifier.size(24.dp))
                        Icon(Icons.Default.ChevronRight, null, Modifier.size(20.dp))
                    },
                    onSelected = ::openPairing,
                )
            }
        } else {
            item {
                val sync = syncState
                SettingsListItem(
                    modifier = Modifier.focusRequester(firstFocusRequester),
                    headlineContent = when (sync) {
                        AulamaSyncState.Idle -> "資料同步"
                        AulamaSyncState.Syncing -> "正在同步"
                        is AulamaSyncState.Synced -> "已同步"
                        is AulamaSyncState.Deferred -> "等待同步"
                    },
                    supportingContent = (sync as? AulamaSyncState.Deferred)?.message
                        ?: "收藏、直播源及優先線路",
                    trailingContent = {
                        val synced = sync is AulamaSyncState.Synced
                        val pending = sync is AulamaSyncState.Deferred
                        Icon(
                            when {
                                synced -> Icons.Default.CloudDone
                                pending -> Icons.Default.CloudOff
                                else -> Icons.Default.CloudSync
                            }, null, Modifier.size(22.dp),
                            tint = when {
                                synced -> Color(0xFF76E9BA)
                                pending -> Color(0xFFFFC47C)
                                else -> TvText
                            },
                        )
                        if (sync !is AulamaSyncState.Syncing) {
                            Text(if (pending) "重試" else "立即同步", style = MaterialTheme.typography.titleMedium)
                        }
                    },
                    onSelected = {
                        if (syncState !is AulamaSyncState.Syncing) {
                            AulamaTvSync.syncNow()
                            Snackbar.show("正在同步收藏、直播源及優先線路")
                        }
                    },
                )
            }
            item {
                SettingsListItem(
                    headlineContent = "登出這部電視",
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.Logout, null, Modifier.size(22.dp), tint = Color(0xFFFF9893))
                    },
                    onSelected = {
                        accountManager.logout()
                        Snackbar.show("已登出 Aulama ID")
                    },
                )
            }
        }
    }

    SimplePopup(
        visibleProvider = { showPairing },
        onDismissRequest = {
            if (state !is AulamaAccountState.SignedIn) accountManager.continueAsGuest()
            showPairing = false
        },
    ) {
        DevicePairingScreen(onClose = { showPairing = false })
    }
}

@Composable
private fun IdentityCard(profile: AulamaAccountProfile?, notice: String?, modifier: Modifier = Modifier) {
    val tier = profile?.avatarTier
    val accent = when (tier) {
        AvatarTier.PRO -> Color(0xFF70F2DF)
        AvatarTier.PRO_X2 -> Color(0xFF9DBBFF)
        AvatarTier.PRO_X5 -> Color(0xFFF3A9FF)
        AvatarTier.MAX -> Color(0xFFFFD382)
        AvatarTier.SUPER_ADMIN -> Color(0xFFFFC4E4)
        null -> Color(0xFF9BDFFF)
    }
    val detail = when {
        profile == null -> "收藏與播放紀錄只儲存在這部電視"
        profile.email != profile.primaryLabel -> profile.email
        else -> null
    }
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .identitySky(tier, profile == null).padding(horizontal = 26.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 136.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            val avatar = Modifier.size(104.dp)
            if (profile == null) GuestAvatar(avatar) else AccountAvatar(profile, avatar)
            Column(
                modifier = Modifier.weight(1f).padding(end = 106.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (profile != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (tier != null) {
                            val icon = if (tier == AvatarTier.SUPER_ADMIN || tier == AvatarTier.MAX) {
                                Icons.Default.Diamond
                            } else Icons.Default.WorkspacePremium
                            Icon(icon, null, Modifier.size(19.dp), tint = accent)
                        }
                        Text(
                            if (tier == AvatarTier.SUPER_ADMIN) "Super Admin" else profile.roleLabel,
                            style = MaterialTheme.typography.titleLarge, color = accent,
                        )
                    }
                }
                Text(
                    profile?.primaryLabel ?: "訪客模式",
                    style = MaterialTheme.typography.headlineLarge, color = TvText,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (!detail.isNullOrBlank()) Text(
                    detail, style = MaterialTheme.typography.titleMedium, color = TvQuiet,
                    maxLines = if (profile == null) 2 else 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!notice.isNullOrBlank()) Text(
            notice, style = MaterialTheme.typography.titleSmall, color = Color(0xFFFFDBA4),
        )
    }
}

@Composable
private fun GuestAvatar(modifier: Modifier) {
    Box(
        modifier.clip(CircleShape).background(
            Brush.linearGradient(listOf(Color(0xFF6CC6E5), Color(0xFF3B68AA), Color(0xFF454388)))
        ).drawWithCache {
            val d = size.minDimension
            val porcelain = Brush.linearGradient(
                listOf(Color.White, Color(0xFFABE4FF)), Offset(d * .32f, d * .34f), Offset(d * .72f, d),
            )
            onDrawBehind {
                drawCircle(porcelain, d * .185f, Offset(d * .5f, d * .38f))
                drawCircle(porcelain, d * .385f, Offset(d * .5f, d * 1.005f))
            }
        },
    )
}

private fun accountNotice(state: AulamaAccountState): String? = when (state) {
    is AulamaAccountState.Guest -> state.notice
    AulamaAccountState.Restoring -> "正在恢復登入"
    AulamaAccountState.StartingPairing -> "正在建立配對碼"
    is AulamaAccountState.Pairing -> if (state.networkRetry) "網絡暫時中斷，將自動重試" else "等待配對確認"
    is AulamaAccountState.Unavailable -> state.message
    AulamaAccountState.Expired -> "配對碼已過期，請重新配對"
    is AulamaAccountState.SignedIn -> state.connectionNotice
}
