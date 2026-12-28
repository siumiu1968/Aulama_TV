package top.yogiczy.mytv.tv.ui.screens.videoplayer

import androidx.compose.animation.core.FastOutSlowInEasing
import top.yogiczy.mytv.tv.ui.material.LoadingAurora
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.setValue
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnAttach
import androidx.lifecycle.viewmodel.compose.viewModel
import top.yogiczy.mytv.tv.ui.material.Visible
import top.yogiczy.mytv.tv.ui.rememberChildPadding
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsViewModel
import top.yogiczy.mytv.tv.ui.screens.videoplayer.components.VideoPlayerError
import top.yogiczy.mytv.tv.ui.screens.videoplayer.components.VideoPlayerMetadata
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.VideoPlayer
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids
import top.yogiczy.mytv.tv.ui.utils.Configs

@Composable
fun VideoPlayerScreen(
    modifier: Modifier = Modifier,
    state: VideoPlayerState = rememberVideoPlayerState(),
    settingsViewModel: SettingsViewModel = viewModel(),
    showMetadataProvider: () -> Boolean = { false },
    showStatus: Boolean = true,
    settingsVisible: Boolean = false,
    awaitingPicture: Boolean = !state.hasRenderedFirstFrame,
    onChooseChannel: () -> Unit = {},
) {
    val context = LocalContext.current
    // This is a channel-level latch. Decoder retries and ordinary buffering
    // after the first picture leave the video surface unobstructed.
    val cover by animateFloatAsState(
        targetValue = if (awaitingPicture) 1f else 0f,
        animationSpec = tween(if (awaitingPicture) 95 else 245, easing = FastOutSlowInEasing),
        label = "first-picture-reveal",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val displayModeModifier = when (state.displayMode) {
            VideoPlayerDisplayMode.ORIGINAL -> Modifier.aspectRatio(state.aspectRatio)
            VideoPlayerDisplayMode.FILL -> Modifier.fillMaxSize()
            VideoPlayerDisplayMode.CROP -> Modifier
                .fillMaxWidth()
                .aspectRatio(state.aspectRatio)
            VideoPlayerDisplayMode.FOUR_THREE -> Modifier.aspectRatio(4f / 3)
            VideoPlayerDisplayMode.SIXTEEN_NINE -> Modifier.aspectRatio(16f / 9)
            VideoPlayerDisplayMode.WIDE -> Modifier.aspectRatio(2.35f / 1)
        }

        val renderMode =
            if (state.requiresSurfaceView) {
                Configs.VideoPlayerRenderMode.SURFACE_VIEW
            } else {
                settingsViewModel.videoPlayerRenderMode
            }
        val outputGeneration = state.videoOutputGeneration

        key(outputGeneration, renderMode) {
            when (renderMode) {
                Configs.VideoPlayerRenderMode.SURFACE_VIEW -> {
                    AndroidView(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .then(displayModeModifier),
                        factory = {
                            SurfaceView(context).apply {
                                // A same-size relay switch can leave a static Compose tree
                                // without a pre-draw to create the replacement Surface.
                                doOnAttach { it.rootView.postInvalidateOnAnimation() }
                            }
                        },
                        update = { state.setVideoSurfaceView(it, outputGeneration) },
                    )
                }

                Configs.VideoPlayerRenderMode.TEXTURE_VIEW -> {
                    AndroidView(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .then(displayModeModifier),
                        factory = { TextureView(context) },
                        update = { state.setVideoTextureView(it, outputGeneration) },
                    )
                }
            }
        }

        if (awaitingPicture || cover > 0f) {
            val loading = state.error == null && !state.hasTerminalRetry
            LoadingAurora(
                modifier = Modifier.graphicsLayer {
                    alpha = cover
                    scaleX = 1f + (1f - cover) * .038f
                    scaleY = scaleX
                },
                moving = loading && state.isPlaybackForeground && !settingsVisible,
                showDots = loading && showStatus,
                status = if (loading) state.retryMessage ?: "正在連接" else "暫時無法播放",
            )
        }
    }

    if (showStatus) VideoPlayerScreenCover(
        onChooseChannel = onChooseChannel,
        showMetadataProvider = showMetadataProvider,
        metadataProvider = state::metadata,
        errorProvider = state::error,
        terminalRetryAvailableProvider = state::hasTerminalRetry,
        playbackForegroundProvider = { state.isPlaybackForeground },
        onRetry = state::retryTerminalError,
    )
}

@Composable
private fun VideoPlayerScreenCover(
    modifier: Modifier = Modifier,
    showMetadataProvider: () -> Boolean = { false },
    metadataProvider: () -> VideoPlayer.Metadata = { VideoPlayer.Metadata() },
    errorProvider: () -> String? = { null },
    terminalRetryAvailableProvider: () -> Boolean = { false },
    playbackForegroundProvider: () -> Boolean = { true },
    onRetry: () -> Unit = {},
    onChooseChannel: () -> Unit = {},
) {
    val childPadding = rememberChildPadding()

    Box(modifier = modifier.fillMaxSize()) {
        Visible(showMetadataProvider) {
            VideoPlayerMetadata(
                modifier = Modifier.padding(start = childPadding.start, top = childPadding.top),
                metadataProvider = metadataProvider,
            )
        }

        VideoPlayerError(
            modifier = Modifier.align(Alignment.Center),
            errorProvider = errorProvider,
            terminalRetryAvailableProvider = terminalRetryAvailableProvider,
            focusRequestKeyProvider = playbackForegroundProvider,
            onRetry = onRetry,
            onChooseChannel = onChooseChannel,
        )
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun VideoPlayerScreenCoverPreview() {
    MyTVTheme {
        PreviewWithLayoutGrids {
            VideoPlayerScreenCover(
                showMetadataProvider = { true },
                metadataProvider = { VideoPlayer.Metadata() },
                errorProvider = { "ERROR_CODE_BEHIND_LIVE_WINDOW" }
            )
        }
    }
}
