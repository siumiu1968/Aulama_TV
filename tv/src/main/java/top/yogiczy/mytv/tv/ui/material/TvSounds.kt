package top.yogiczy.mytv.tv.ui.material

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.staticCompositionLocalOf
import top.yogiczy.mytv.tv.R
import top.yogiczy.mytv.tv.ui.utils.Configs

internal val LocalTvSounds = staticCompositionLocalOf<TvSounds?> { null }

/** Short local cues share one pool. They never take audio focus from playback. */
internal class TvSounds(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(3)
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build())
        .build()
    private val ready = mutableSetOf<Int>()
    private val opening: Int
    private val focus: Int
    private val select: Int
    private var pendingOpening = 0L
    private var moveUntil = 0L
    private var lastMove = 0L
    private var lastSelect = 0L
    private var released = false

    init {
        pool.setOnLoadCompleteListener { _, id, result ->
            if (!released && result == 0) {
                ready.add(id)
                playOpeningIfReady()
            }
        }
        opening = pool.load(context, R.raw.tv_opening, 1)
        focus = pool.load(context, R.raw.tv_focus, 1)
        select = pool.load(context, R.raw.tv_confirm, 1)
    }

    fun startOpening() {
        if (openingClaimed) return
        openingClaimed = true
        if (!Configs.appOpeningSound) return
        pendingOpening = SystemClock.uptimeMillis() + 450L
        playOpeningIfReady()
    }

    private fun playOpeningIfReady() {
        if (pendingOpening == 0L || opening !in ready) return
        if (SystemClock.uptimeMillis() <= pendingOpening && Configs.appOpeningSound) play(opening)
        pendingOpening = 0L
    }

    fun key(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN) return
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_TAB -> moveUntil = SystemClock.uptimeMillis() + 185L
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A ->
                if (event.repeatCount == 0) confirm()
        }
    }

    // Initial focus, restored focus and a key pressed against a list boundary stay silent.
    fun moved() {
        val now = SystemClock.uptimeMillis()
        if (now > moveUntil) return
        moveUntil = 0L
        if (now - lastMove < 80L || !Configs.appControlSounds) return
        lastMove = now
        play(focus)
    }

    fun confirm() {
        moveUntil = 0L
        val now = SystemClock.uptimeMillis()
        if (now - lastSelect < 85L || !Configs.appControlSounds) return
        lastSelect = now
        play(select)
    }

    private fun play(id: Int) {
        if (!released && id in ready) pool.play(id, 1f, 1f, 1, 0, 1f)
    }

    fun release() {
        released = true
        pool.setOnLoadCompleteListener(null)
        pool.release()
    }

    private companion object {
        // An Activity recreation or a trip back from Settings is not a new app launch.
        var openingClaimed = false
    }
}
