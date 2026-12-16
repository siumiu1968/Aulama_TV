package top.yogiczy.mytv.tv.ui.material

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideOut
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.tv.material3.MaterialTheme
import top.yogiczy.mytv.tv.ui.utils.captureBackKey
import top.yogiczy.mytv.tv.ui.utils.ifElse
import top.yogiczy.mytv.tv.ui.utils.saveFocusRestorer
import top.yogiczy.mytv.tv.ui.utils.saveRequestFocus
import java.util.UUID

class PopupManager {
    private val stack = mutableListOf<StackItem>()

    private var generation = 0L

    fun push(focusRequester: FocusRequester, emitter: Boolean = false) {
        generation++
        if (stack.lastOrNull()?.focusRequester !== focusRequester) {
            stack.add(StackItem(focusRequester, emitter))
        }
    }

    fun pop(closing: FocusRequester, view: android.view.View) {
        val index = stack.indexOfLast { it.focusRequester === closing && !it.emitter }
        if (index < 0) return
        val wasTop = index == stack.lastIndex
        stack.removeAt(index)
        val owner = stack.getOrNull(index - 1)
        if (owner?.emitter == true) stack.removeAt(index - 1)
        if (!wasTop || owner == null) return

        // Requesting focus during onDispose can lose it again when Compose
        // detaches the outgoing focus target. Do not steal a newer popup's focus.
        val ticket = ++generation
        view.postOnAnimation {
            if (ticket != generation || !view.isAttachedToWindow) return@postOnAnimation
            val restored = owner.focusRequester.saveRequestFocus().isSuccess
            if (!restored && owner.emitter) stack.lastOrNull()?.focusRequester?.saveRequestFocus()
        }
    }

    class StackItem(
        val focusRequester: FocusRequester,
        val emitter: Boolean = false,
    )
}

val LocalPopupManager = compositionLocalOf { PopupManager() }

fun Modifier.popupable() = composed {
    val popupManager = LocalPopupManager.current
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }

    DisposableEffect(Unit) {
        focusRequester.saveRequestFocus()
        popupManager.push(focusRequester)
        onDispose { popupManager.pop(focusRequester, view) }
    }

    saveFocusRestorer()
        .focusRequester(focusRequester)
        .focusable()
}

@Composable
fun PopupContent(
    modifier: Modifier = Modifier,
    visibleProvider: () -> Boolean,
    onDismissRequest: (() -> Unit)? = null,
    withBackground: Boolean = false,
    origin: TransformOrigin = TransformOrigin.Center,
    transition: MutableTransitionState<Boolean> = remember { MutableTransitionState(false) },
    content: @Composable BoxScope.() -> Unit,
) {
    val visible = visibleProvider()
    transition.targetState = visible
    val side = (origin.pivotFractionX - 0.5f) * 2f
    val vertical = (origin.pivotFractionY - 0.5f) * 2f
    AnimatedVisibility(
        visibleState = transition,
        enter = fadeIn(tween(160)) + scaleIn(
            initialScale = 0.966f, transformOrigin = origin,
            animationSpec = spring(dampingRatio = 0.9f, stiffness = 360f),
        ) + slideIn(tween(265, easing = LinearOutSlowInEasing)) {
            IntOffset((it.width * side * 0.02f).toInt(), (it.height * vertical * 0.035f).toInt())
        },
        exit = fadeOut(tween(150)) + scaleOut(
            targetScale = 0.978f, transformOrigin = origin,
            animationSpec = tween(180, easing = FastOutLinearInEasing),
        ) + slideOut(tween(180, easing = FastOutLinearInEasing)) {
            IntOffset((it.width * side * 0.022f).toInt(), (it.height * vertical * 0.035f).toInt())
        },
    ) {
        // A nested drawer owns focus until its children leave the composition.
        // Releasing just the container first drops focus again on child disposal.
        Box(
            modifier
                .fillMaxSize()
                .then(if (visible || withBackground) Modifier.popupable() else Modifier)
                .then(if (visible) Modifier.pointerInput(Unit) { detectTapGestures { onDismissRequest?.invoke() } }
                    .captureBackKey { onDismissRequest?.invoke() }
                else Modifier.onPreviewKeyEvent { true })
                .ifElse(withBackground, Modifier.background(MaterialTheme.colorScheme.background.copy(0.24f))),
        ) {
            content()
        }
    }
}

@Composable
fun SimplePopup(
    modifier: Modifier = Modifier,
    visibleProvider: () -> Boolean,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val transition = remember { MutableTransitionState(false) }
    transition.targetState = visibleProvider()
    val popupState = LocalPopupState.current
    val currentContent = rememberUpdatedState(content)
    val currentModifier = rememberUpdatedState(modifier)
    val currentDismiss = rememberUpdatedState(onDismissRequest)
    if (transition.targetState || transition.currentState || !transition.isIdle) {
        // Keep a single portal mounted until its exit completes, even on fast reopen.
        DisposableEffect(popupState, transition) {
            val entry = PopupState {
                // Keep the settings row focused in its own window. A nested panel
                // must never transfer D-pad focus to the player underneath it.
                Dialog(
                    onDismissRequest = { currentDismiss.value?.invoke() },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                ) {
                    PopupContent(
                        modifier = currentModifier.value,
                        visibleProvider = { transition.targetState },
                        onDismissRequest = currentDismiss.value,
                        withBackground = true,
                        transition = transition,
                        content = currentContent.value,
                    )
                }
            }
            popupState.add(entry)
            onDispose { popupState.remove(entry) }
        }
    }
}

data class PopupState(
    val key: String = UUID.randomUUID().toString(),
    val composableReference: @Composable () -> Unit = {},
)

val LocalPopupState = compositionLocalOf { mutableStateListOf<PopupState>() }

@Composable
fun PopupHandleableApplication(
    applicationContent: @Composable () -> Unit
) {
    val popupState = LocalPopupState.current

    Box(modifier = Modifier.fillMaxSize()) {
        applicationContent()

        popupState.forEach { entry ->
            key(entry.key) { entry.composableReference() }
        }
    }
}
