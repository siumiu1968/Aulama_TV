package top.yogiczy.mytv.tv.ui.screens.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Update
import androidx.compose.ui.graphics.vector.ImageVector

enum class SettingsCategories(
    val icon: ImageVector,
    val title: String,
    val tint: Color,
) {
    ACCOUNT(Icons.Default.AccountCircle, "Aulama ID", Color(0xFFC9B6F9)),
    APP(Icons.Default.Settings, "一般", Color(0xFFB6CBDC)),
    IPTV(Icons.Default.LiveTv, "頻道", Color(0xFF79D6BD)),
    VIDEO_PLAYER(Icons.Default.SmartDisplay, "播放", Color(0xFFF4A4AD)),
    UI(Icons.Default.DisplaySettings, "顯示", Color(0xFF93BEFA)),
    EPG(Icons.Default.Menu, "節目", Color(0xFFF4BE86)),
    UPDATE(Icons.Default.Update, "更新", Color(0xFF85D7E7)),
    ABOUT(Icons.Default.Info, "關於", Color(0xFF94CDFA)),
}
