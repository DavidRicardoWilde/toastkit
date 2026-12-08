package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import java.util.UUID

/** The frames of the views marked with [toastObstruction], in window coordinates. */
internal class ToastObstructionRegistry {
    val frames = mutableStateMapOf<String, Rect>()

    fun set(frame: Rect?, id: String) {
        if (frame == null) frames.remove(id) else if (frames[id] != frame) frames[id] = frame
    }
}

internal val LocalToastObstructions = staticCompositionLocalOf<ToastObstructionRegistry?> { null }

/**
 * Marks this view as covering the screen, so a toast stack that can see it lifts itself
 * clear: a custom tab bar, a floating player, a bottom sheet's handle.
 *
 * A stack sees every marked view inside the content of its [Toasts], and inside the
 * nearest [ToastObstructionScope] around it. Only what sits toward the stack's own edge
 * counts: a bar at the top of the screen is not in a bottom stack's way.
 *
 * ```kotlin
 * Toasts(toasts) {
 *     Box {
 *         MyScreen()
 *         MiniPlayer(Modifier.align(Alignment.BottomCenter).toastObstruction())
 *     }
 * }
 * ```
 *
 * @param isActive Whether the view is in the way right now, such as a player that is
 *   showing. `false` clears it without removing the modifier.
 */
public fun Modifier.toastObstruction(isActive: Boolean = true): Modifier = composed {
    val registry = LocalToastObstructions.current
    val id = remember { UUID.randomUUID().toString() }
    var frame by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(registry, frame, isActive) {
        registry?.set(if (isActive) frame else null, id)
    }
    DisposableEffect(registry) {
        onDispose { registry?.set(null, id) }
    }
    onGloballyPositioned { frame = it.boundsInWindow() }
}

/**
 * Gives the views inside [content] an obstruction scope of their own, for a stack that is
 * not an ancestor of them: wrap the layout that holds both the stack and, beside it, the
 * marked view.
 *
 * [Toasts] already gives its own content a scope, so a marked view inside the content it
 * draws over needs nothing more.
 */
@Composable
public fun ToastObstructionScope(content: @Composable () -> Unit) {
    val registry = remember { ToastObstructionRegistry() }
    CompositionLocalProvider(LocalToastObstructions provides registry, content = content)
}
