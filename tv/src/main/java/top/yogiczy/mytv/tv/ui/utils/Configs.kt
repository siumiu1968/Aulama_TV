package top.yogiczy.mytv.tv.ui.utils

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeReserveList
import top.yogiczy.mytv.core.data.entities.epgsource.EpgSource
import top.yogiczy.mytv.core.data.entities.epgsource.EpgSourceList
import top.yogiczy.mytv.core.data.entities.iptvsource.IptvSource
import top.yogiczy.mytv.core.data.entities.iptvsource.IptvSourceList
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.core.data.utils.SP
import top.yogiczy.mytv.tv.caption.LiveCaptionMode
import top.yogiczy.mytv.tv.ui.screens.videoplayer.VideoPlayerDisplayMode

/**
 * 應用配置
 */
object Configs {
    enum class KEY {
        /** ==================== 應用 ==================== */
        /** 開機自啓 */
        APP_BOOT_LAUNCH,
        APP_OPENING_SOUND,
        APP_CONTROL_SOUNDS,

        /** 上一次最新版本 */
        APP_LAST_LATEST_VERSION,

        /** 協議已同意 */
        APP_AGREEMENT_AGREED,

        /** ==================== 調式 ==================== */
        /** 顯示fps */
        DEBUG_SHOW_FPS,

        /** 播放器詳細信息 */
        DEBUG_SHOW_VIDEO_PLAYER_METADATA,

        /** 顯示佈局網格 */
        DEBUG_SHOW_LAYOUT_GRIDS,

        /** ==================== 直播源 ==================== */
        /** 上一次頻道序號 */
        IPTV_LAST_CHANNEL_IDX,

        /** 換台反轉 */
        IPTV_CHANNEL_CHANGE_FLIP,

        /** 當前直播源 */
        IPTV_SOURCE_CURRENT,

        /** 直播源列表 */
        IPTV_SOURCE_LIST,

        /** 直播源緩存時間（毫秒） */
        IPTV_SOURCE_CACHE_TIME,

        /** 直播源可播放host列表 */
        IPTV_PLAYABLE_HOST_LIST,

        /** 是否啓用數字選台 */
        IPTV_CHANNEL_NO_SELECT_ENABLE,

        /** 是否啓用直播源頻道收藏 */
        IPTV_CHANNEL_FAVORITE_ENABLE,

        /** 顯示直播源頻道收藏列表 */
        IPTV_CHANNEL_FAVORITE_LIST_VISIBLE,

        /** 直播源頻道收藏列表 */
        IPTV_CHANNEL_FAVORITE_LIST,

        /** 直播源頻道收藏換台邊界跳出 */
        IPTV_CHANNEL_FAVORITE_CHANGE_BOUNDARY_JUMP_OUT,

        /** 直播源分組隱藏列表 */
        IPTV_CHANNEL_GROUP_HIDDEN_LIST,

        /** 混合模式 */
        IPTV_HYBRID_MODE,

        IPTV_CHANNEL_URL_INDEX,

        /** 即時字幕顯示模式 */
        IPTV_LIVE_CAPTION_MODE,

        /** ==================== 節目單 ==================== */
        /** 啓用節目單 */
        EPG_ENABLE,

        /** 當前節目單來源 */
        EPG_SOURCE_CURRENT,

        /** 節目單來源列表 */
        EPG_SOURCE_LIST,

        /** 節目單刷新時間閾值（小時） */
        EPG_REFRESH_TIME_THRESHOLD,

        /** 節目預約列表 */
        EPG_CHANNEL_RESERVE_LIST,

        /** ==================== 界面 ==================== */
        /** 顯示節目進度 */
        UI_SHOW_EPG_PROGRAMME_PROGRESS,

        /** 顯示常駐節目進度 */
        UI_SHOW_EPG_PROGRAMME_PERMANENT_PROGRESS,

        /** 顯示台標 */
        UI_SHOW_CHANNEL_LOGO,

        /** 使用經典選台界面 */
        UI_USE_CLASSIC_PANEL_SCREEN,

        /** 界面密度縮放比例 */
        UI_DENSITY_SCALE_RATIO,

        /** 界面字體縮放比例 */
        UI_FONT_SCALE_RATIO,

        /** 時間顯示模式 */
        UI_TIME_SHOW_MODE,

        /** 焦點優化 */
        UI_FOCUS_OPTIMIZE,

        /** 自動關閉界面延時 */
        UI_SCREEN_AUTO_CLOSE_DELAY,

        /** ==================== 更新 ==================== */
        /** 更新強提醒 */
        UPDATE_FORCE_REMIND,

        /** 更新通道 */
        UPDATE_CHANNEL,

        /** ==================== 播放器 ==================== */
        /** 播放器 自定義ua */
        VIDEO_PLAYER_USER_AGENT,

        /** 播放器 加載超時 */
        VIDEO_PLAYER_LOAD_TIMEOUT,
        VIDEO_PLAYER_LIVE_RESERVE,

        /** 播放器 顯示模式 */
        VIDEO_PLAYER_DISPLAY_MODE,

        /** 播放器 強制音頻軟解 */
        VIDEO_PLAYER_FORCE_AUDIO_SOFT_DECODE,

        /** 播放器 渲染方式 */
        VIDEO_PLAYER_RENDER_MODE,

        /** 播放器 類型 */
        VIDEO_PLAYER_TYPE,

        /** 播放器 停止上一媒體項 */
        VIDEO_PLAYER_STOP_PREVIOUS_MEDIA_ITEM,

        /** 播放器 跳過同一VSync渲染多幀 */
        VIDEO_PLAYER_SKIP_MULTIPLE_FRAMES_ON_SAME_VSYNC,
    }

    /** ==================== 應用 ==================== */
    /** 開機自啓 */
    var appBootLaunch: Boolean
        get() = SP.getBoolean(KEY.APP_BOOT_LAUNCH.name, false)
        set(value) = SP.putBoolean(KEY.APP_BOOT_LAUNCH.name, value)

    var appOpeningSound: Boolean
        get() = SP.getBoolean(KEY.APP_OPENING_SOUND.name, true)
        set(value) = SP.putBoolean(KEY.APP_OPENING_SOUND.name, value)

    var appControlSounds: Boolean
        get() = SP.getBoolean(KEY.APP_CONTROL_SOUNDS.name, true)
        set(value) = SP.putBoolean(KEY.APP_CONTROL_SOUNDS.name, value)

    /** 上一次最新版本 */
    var appLastLatestVersion: String
        get() = SP.getString(KEY.APP_LAST_LATEST_VERSION.name, "")
        set(value) = SP.putString(KEY.APP_LAST_LATEST_VERSION.name, value)

    /** 協議已同意 */
    var appAgreementAgreed: Boolean
        get() = SP.getBoolean(KEY.APP_AGREEMENT_AGREED.name, false)
        set(value) = SP.putBoolean(KEY.APP_AGREEMENT_AGREED.name, value)

    /** ==================== 調式 ==================== */
    /** 顯示fps */
    var debugShowFps: Boolean
        get() = SP.getBoolean(KEY.DEBUG_SHOW_FPS.name, false)
        set(value) = SP.putBoolean(KEY.DEBUG_SHOW_FPS.name, value)

    /** 播放器詳細信息 */
    var debugShowVideoPlayerMetadata: Boolean
        get() = SP.getBoolean(KEY.DEBUG_SHOW_VIDEO_PLAYER_METADATA.name, false)
        set(value) = SP.putBoolean(KEY.DEBUG_SHOW_VIDEO_PLAYER_METADATA.name, value)

    /** 顯示佈局網格 */
    var debugShowLayoutGrids: Boolean
        get() = SP.getBoolean(KEY.DEBUG_SHOW_LAYOUT_GRIDS.name, false)
        set(value) = SP.putBoolean(KEY.DEBUG_SHOW_LAYOUT_GRIDS.name, value)

    /** ==================== 直播源 ==================== */
    /** 上一次直播源序號 */
    var iptvLastChannelIdx: Int
        get() = SP.getInt(KEY.IPTV_LAST_CHANNEL_IDX.name, 0)
        set(value) = SP.putInt(KEY.IPTV_LAST_CHANNEL_IDX.name, value)

    /** 換台反轉 */
    var iptvChannelChangeFlip: Boolean
        get() = SP.getBoolean(KEY.IPTV_CHANNEL_CHANGE_FLIP.name, false)
        set(value) = SP.putBoolean(KEY.IPTV_CHANNEL_CHANGE_FLIP.name, value)

    /** 當前直播源 */
    var iptvSourceCurrent: IptvSource
        get() {
            val source = Json.decodeFromString<IptvSource>(
                SP.getString(KEY.IPTV_SOURCE_CURRENT.name, "")
                    .ifBlank { Json.encodeToString(Constants.IPTV_SOURCE_LIST.first()) }
            )
            val isLegacyHongKongSource = source.name == "香港台精選（預設）" &&
                source.url.contains("gist.githubusercontent.com/siumiu1968/b6f1358a2504d228636149de4ca8d5e0/raw/")
            val defaultSource = Constants.IPTV_SOURCE_LIST.first()
            return if ((isLegacyHongKongSource || Constants.isAulamaManagedSource(source)) && source != defaultSource) {
                defaultSource.also { migrated ->
                    SP.putString(KEY.IPTV_SOURCE_CURRENT.name, Json.encodeToString(migrated))
                }
            } else {
                source
            }
        }
        set(value) = SP.putString(KEY.IPTV_SOURCE_CURRENT.name, Json.encodeToString(value))

    /** 直播源列表 */
    var iptvSourceList: IptvSourceList
        get() = Json.decodeFromString(
            SP.getString(KEY.IPTV_SOURCE_LIST.name, Json.encodeToString(IptvSourceList()))
        )
        set(value) = SP.putString(KEY.IPTV_SOURCE_LIST.name, Json.encodeToString(value))

    /** 直播源緩存時間（毫秒） */
    var iptvSourceCacheTime: Long
        get() = SP.getLong(KEY.IPTV_SOURCE_CACHE_TIME.name, Constants.IPTV_SOURCE_CACHE_TIME)
        set(value) = SP.putLong(KEY.IPTV_SOURCE_CACHE_TIME.name, value)

    var iptvChannelUrlIdx: Map<String, Int>
        get() {
            var jsonString=SP.getString(KEY.IPTV_CHANNEL_URL_INDEX.name, "")
            if (jsonString.isBlank()) {
                jsonString = "{}"
            }
            // 將 JSON 字符串轉換回 Map
            val gson = Gson()
            val type = object : TypeToken<Map<String, Int>>() {}.type
            return gson.fromJson(jsonString, type)
        }
        set(value) {    // 將 Map 轉換為 JSON 字符串
            val gson = Gson()
            val jsonString = gson.toJson(value)
            SP.putString(KEY.IPTV_CHANNEL_URL_INDEX.name, jsonString)
        }

    var liveCaptionMode: LiveCaptionMode
        get() = LiveCaptionMode.fromStorageValue(
            SP.getString(KEY.IPTV_LIVE_CAPTION_MODE.name, LiveCaptionMode.OFF.storageValue)
        )
        set(value) = SP.putString(KEY.IPTV_LIVE_CAPTION_MODE.name, value.storageValue)


    /** 直播源可播放host列表 */
    var iptvPlayableHostList: Set<String>
        get() = SP.getStringSet(KEY.IPTV_PLAYABLE_HOST_LIST.name, emptySet())
        set(value) = SP.putStringSet(KEY.IPTV_PLAYABLE_HOST_LIST.name, value)

    /** 是否啓用數字選台 */
    var iptvChannelNoSelectEnable: Boolean
        get() = SP.getBoolean(KEY.IPTV_CHANNEL_NO_SELECT_ENABLE.name, true)
        set(value) = SP.putBoolean(KEY.IPTV_CHANNEL_NO_SELECT_ENABLE.name, value)

    /** 是否啓用直播源頻道收藏 */
    var iptvChannelFavoriteEnable: Boolean
        get() = SP.getBoolean(KEY.IPTV_CHANNEL_FAVORITE_ENABLE.name, true)
        set(value) = SP.putBoolean(KEY.IPTV_CHANNEL_FAVORITE_ENABLE.name, value)

    /** 顯示直播源頻道收藏列表 */
    var iptvChannelFavoriteListVisible: Boolean
        get() = SP.getBoolean(KEY.IPTV_CHANNEL_FAVORITE_LIST_VISIBLE.name, false)
        set(value) = SP.putBoolean(KEY.IPTV_CHANNEL_FAVORITE_LIST_VISIBLE.name, value)

    /** 直播源頻道收藏列表 */
    var iptvChannelFavoriteList: Set<String>
        get() = SP.getStringSet(KEY.IPTV_CHANNEL_FAVORITE_LIST.name, emptySet())
        set(value) = SP.putStringSet(KEY.IPTV_CHANNEL_FAVORITE_LIST.name, value)

    /** 直播源頻道收藏換台邊界跳出 */
    var iptvChannelFavoriteChangeBoundaryJumpOut: Boolean
        get() = SP.getBoolean(KEY.IPTV_CHANNEL_FAVORITE_CHANGE_BOUNDARY_JUMP_OUT.name, true)
        set(value) = SP.putBoolean(KEY.IPTV_CHANNEL_FAVORITE_CHANGE_BOUNDARY_JUMP_OUT.name, value)

    /** 直播源分組隱藏列表 */
    var iptvChannelGroupHiddenList: Set<String>
        get() = SP.getStringSet(KEY.IPTV_CHANNEL_GROUP_HIDDEN_LIST.name, emptySet())
        set(value) = SP.putStringSet(KEY.IPTV_CHANNEL_GROUP_HIDDEN_LIST.name, value)

    /** 混合模式 */
    var iptvHybridMode: IptvHybridMode
        get() = IptvHybridMode.fromValue(
            SP.getInt(KEY.IPTV_HYBRID_MODE.name, IptvHybridMode.DISABLE.value)
        )
        set(value) = SP.putInt(KEY.IPTV_HYBRID_MODE.name, value.value)

    /** ==================== 節目單 ==================== */
    /** 啓用節目單 */
    var epgEnable: Boolean
        get() = SP.getBoolean(KEY.EPG_ENABLE.name, true)
        set(value) = SP.putBoolean(KEY.EPG_ENABLE.name, value)

    /** 當前節目單來源 */
    var epgSourceCurrent: EpgSource
        get() {
            val saved: EpgSource = Json.decodeFromString(
                SP.getString(KEY.EPG_SOURCE_CURRENT.name, "")
                    .ifBlank { Json.encodeToString(Constants.EPG_SOURCE_LIST.first()) }
            )
            if (saved.url !in Constants.LEGACY_DEFAULT_EPG_URLS) return saved

            val migrated = Constants.EPG_SOURCE_TRADITIONAL
            SP.putString(KEY.EPG_SOURCE_CURRENT.name, Json.encodeToString(migrated))
            return migrated
        }
        set(value) = SP.putString(KEY.EPG_SOURCE_CURRENT.name, Json.encodeToString(value))

    /** 節目單來源列表 */
    var epgSourceList: EpgSourceList
        get() = Json.decodeFromString(
            SP.getString(KEY.EPG_SOURCE_LIST.name, Json.encodeToString(EpgSourceList()))
        )
        set(value) = SP.putString(KEY.EPG_SOURCE_LIST.name, Json.encodeToString(value))

    /** 節目單刷新時間閾值（小時） */
    var epgRefreshTimeThreshold: Int
        get() = SP.getInt(KEY.EPG_REFRESH_TIME_THRESHOLD.name, Constants.EPG_REFRESH_TIME_THRESHOLD)
        set(value) = SP.putInt(KEY.EPG_REFRESH_TIME_THRESHOLD.name, value)

    /** 節目預約列表 */
    var epgChannelReserveList: EpgProgrammeReserveList
        get() = Json.decodeFromString(
            SP.getString(
                KEY.EPG_CHANNEL_RESERVE_LIST.name, Json.encodeToString(EpgProgrammeReserveList())
            )
        )
        set(value) = SP.putString(KEY.EPG_CHANNEL_RESERVE_LIST.name, Json.encodeToString(value))

    /** ==================== 界面 ==================== */
    /** 顯示節目進度 */
    var uiShowEpgProgrammeProgress: Boolean
        get() = SP.getBoolean(KEY.UI_SHOW_EPG_PROGRAMME_PROGRESS.name, true)
        set(value) = SP.putBoolean(KEY.UI_SHOW_EPG_PROGRAMME_PROGRESS.name, value)

    /** 顯示常駐節目進度 */
    var uiShowEpgProgrammePermanentProgress: Boolean
        get() = SP.getBoolean(KEY.UI_SHOW_EPG_PROGRAMME_PERMANENT_PROGRESS.name, false)
        set(value) = SP.putBoolean(KEY.UI_SHOW_EPG_PROGRAMME_PERMANENT_PROGRESS.name, value)

    /** 顯示台標 */
    var uiShowChannelLogo: Boolean
        get() = SP.getBoolean(KEY.UI_SHOW_CHANNEL_LOGO.name, true)
        set(value) = SP.putBoolean(KEY.UI_SHOW_CHANNEL_LOGO.name, value)

    /** 使用經典選台界面 */
    var uiUseClassicPanelScreen: Boolean
        get() = SP.getBoolean(KEY.UI_USE_CLASSIC_PANEL_SCREEN.name, true)
        set(value) = SP.putBoolean(KEY.UI_USE_CLASSIC_PANEL_SCREEN.name, value)

    /** 界面密度縮放比例 */
    var uiDensityScaleRatio: Float
        get() = SP.getFloat(KEY.UI_DENSITY_SCALE_RATIO.name, 0f)
        set(value) = SP.putFloat(KEY.UI_DENSITY_SCALE_RATIO.name, value)

    /** 界面字體縮放比例 */
    var uiFontScaleRatio: Float
        get() = SP.getFloat(KEY.UI_FONT_SCALE_RATIO.name, 1f)
        set(value) = SP.putFloat(KEY.UI_FONT_SCALE_RATIO.name, value)

    /** 時間顯示模式 */
    var uiTimeShowMode: UiTimeShowMode
        get() = UiTimeShowMode.fromValue(
            SP.getInt(KEY.UI_TIME_SHOW_MODE.name, UiTimeShowMode.HALF_HOUR.value)
        )
        set(value) = SP.putInt(KEY.UI_TIME_SHOW_MODE.name, value.value)

    /** 焦點優化 */
    var uiFocusOptimize: Boolean
        get() = SP.getBoolean(KEY.UI_FOCUS_OPTIMIZE.name, true)
        set(value) = SP.putBoolean(KEY.UI_FOCUS_OPTIMIZE.name, value)

    /** 自動關閉界面延時 */
    var uiScreenAutoCloseDelay: Long
        get() =
            SP.getLong(KEY.UI_SCREEN_AUTO_CLOSE_DELAY.name, Constants.UI_SCREEN_AUTO_CLOSE_DELAY)
        set(value) = SP.putLong(KEY.UI_SCREEN_AUTO_CLOSE_DELAY.name, value)

    /** ==================== 更新 ==================== */
    /** 更新強提醒 */
    var updateForceRemind: Boolean
        get() = SP.getBoolean(KEY.UPDATE_FORCE_REMIND.name, true)
        set(value) = SP.putBoolean(KEY.UPDATE_FORCE_REMIND.name, value)

    /** 更新通道 */
    var updateChannel: String
        get() = SP.getString(KEY.UPDATE_CHANNEL.name, "stable")
        set(value) = SP.putString(KEY.UPDATE_CHANNEL.name, value)

    /** ==================== 播放器 ==================== */
    /** 播放器 自定義ua */
    var videoPlayerUserAgent: String
        get() = SP.getString(KEY.VIDEO_PLAYER_USER_AGENT.name, "").ifBlank {
            Constants.VIDEO_PLAYER_USER_AGENT
        }
        set(value) = SP.putString(KEY.VIDEO_PLAYER_USER_AGENT.name, value)

    var videoPlayerLiveReserve: Boolean
        get() = SP.getBoolean(KEY.VIDEO_PLAYER_LIVE_RESERVE.name, false)
        set(value) = SP.putBoolean(KEY.VIDEO_PLAYER_LIVE_RESERVE.name, value)

    /** 播放器 加載超時 */
    var videoPlayerLoadTimeout: Long
        get() = SP.getLong(KEY.VIDEO_PLAYER_LOAD_TIMEOUT.name, Constants.VIDEO_PLAYER_LOAD_TIMEOUT)
        set(value) = SP.putLong(KEY.VIDEO_PLAYER_LOAD_TIMEOUT.name, value)

    /** 播放器 顯示模式 */
    var videoPlayerDisplayMode: VideoPlayerDisplayMode
        get() = VideoPlayerDisplayMode.fromValue(
            SP.getInt(KEY.VIDEO_PLAYER_DISPLAY_MODE.name, VideoPlayerDisplayMode.ORIGINAL.value)
        )
        set(value) = SP.putInt(KEY.VIDEO_PLAYER_DISPLAY_MODE.name, value.value)

    /** 播放器 強制音頻軟解 */
    var videoPlayerForceSoftDecode: Boolean
        get() = SP.getBoolean(KEY.VIDEO_PLAYER_FORCE_AUDIO_SOFT_DECODE.name, false)
        set(value) = SP.putBoolean(KEY.VIDEO_PLAYER_FORCE_AUDIO_SOFT_DECODE.name, value)

    /** 播放器 渲染方式 */
    var videoPlayerRenderMode: VideoPlayerRenderMode
        get() = VideoPlayerRenderMode.fromValue(
            SP.getInt(KEY.VIDEO_PLAYER_RENDER_MODE.name, VideoPlayerRenderMode.SURFACE_VIEW.value)
        )
        set(value) = SP.putInt(KEY.VIDEO_PLAYER_RENDER_MODE.name, value.value)

    /** 播放器 停止上一媒體項 */
    var videoPlayerStopPreviousMediaItem: Boolean
        get() = SP.getBoolean(KEY.VIDEO_PLAYER_STOP_PREVIOUS_MEDIA_ITEM.name, true)
        set(value) = SP.putBoolean(KEY.VIDEO_PLAYER_STOP_PREVIOUS_MEDIA_ITEM.name, value)

    /** 播放器 跳過同一VSync渲染多幀 */
    var videoPlayerSkipMultipleFramesOnSameVSync: Boolean
        get() = SP.getBoolean(KEY.VIDEO_PLAYER_SKIP_MULTIPLE_FRAMES_ON_SAME_VSYNC.name, false)
        set(value) = SP.putBoolean(KEY.VIDEO_PLAYER_SKIP_MULTIPLE_FRAMES_ON_SAME_VSYNC.name, value)

    /** 播放器類型 */
    enum class VideoPlayerType(val label: String) {
        IJK("IJK Player"),
        MEDIA3("Media3 Player")
    }

    // Empty preference means automatic. Keep existing IJK / MEDIA3 installs intact.
    var playerChoice: VideoPlayerType?
        get() {
            val stored = SP.getString(KEY.VIDEO_PLAYER_TYPE.name, "")
            return VideoPlayerType.values().firstOrNull { it.name == stored }
        }
        set(value) = SP.putString(KEY.VIDEO_PLAYER_TYPE.name, value?.name.orEmpty())

    val hasUserPlayerChoice: Boolean
        get() = playerChoice != null || videoPlayerForceSoftDecode

    val videoPlayerType: VideoPlayerType
        get() = playerChoice ?: VideoPlayerType.IJK

    enum class UiTimeShowMode(val value: Int) {
        /** 隱藏 */
        HIDDEN(0),

        /** 常顯 */
        ALWAYS(1),

        /** 整點 */
        EVERY_HOUR(2),

        /** 半點 */
        HALF_HOUR(3);

        companion object {
            fun fromValue(value: Int): UiTimeShowMode {
                return entries.firstOrNull { it.value == value } ?: ALWAYS
            }
        }
    }

    enum class IptvHybridMode(val value: Int) {
        /** 禁用 */
        DISABLE(0),

        /** 直播源優先 */
        IPTV_FIRST(1),

        /** 混合優先 */
        HYBRID_FIRST(2);

        companion object {
            fun fromValue(value: Int): IptvHybridMode {
                return entries.firstOrNull { it.value == value } ?: DISABLE
            }
        }
    }

    enum class VideoPlayerRenderMode(val value: Int, val label: String) {
        /** SurfaceView */
        SURFACE_VIEW(0, "SurfaceView"),

        /** TextureView */
        TEXTURE_VIEW(1, "TextureView");

        companion object {
            fun fromValue(value: Int): VideoPlayerRenderMode {
                return entries.firstOrNull { it.value == value } ?: SURFACE_VIEW
            }
        }
    }
}
