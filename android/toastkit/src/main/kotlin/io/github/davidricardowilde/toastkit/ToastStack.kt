package io.github.davidricardowilde.toastkit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

/**
 * Draws [center]'s toasts over [content]: the Compose counterpart of SwiftUI's
 * `.toasts(_:placement:width:onTap:)`.
 *
 * ```kotlin
 * val toasts = remember { ToastCenter() }
 *
 * Toasts(toasts) { MyScreen() }                                 // bottom, 60% wide
 * Toasts(toasts, placement = ToastPlacement.Top) { MyScreen() } // from the top
 * Toasts(toasts, width = ToastWidth.Fraction(0.9f)) { … }       // 90% of the safe area
 * Toasts(toasts, onTap = { open(it) }) { … }                     // tap to open
 * ```
 *
 * Cards are drawn by the [ToastStyle] in effect ([GlassToastStyle] unless set with
 * [ToastEnvironment]) and observed with its `onToastAction`.
 *
 * The stack keeps inside [windowInsets], the safe drawing area by default, so an
 * edge-to-edge screen's system bars are already clear. Anything else covering the screen,
 * such as a custom tab bar or a floating player, is cleared by marking it with
 * [toastObstruction]; a marked view inside [content] needs no further setup.
 *
 * @param center The model to draw. Keep it in `remember`, or in a view model.
 * @param placement The edge the stack hangs from. Bottom by default.
 * @param width How wide cards are drawn, against the safe-area width. Omit it for the
 *   width of the [ToastMetrics] in effect: 60% by default. An explicit width always wins.
 * @param onTap Runs for a tapped toast that has no tap action of its own, then the toast
 *   is dismissed. Omit it to leave such toasts inert to taps.
 */
@Composable
public fun Toasts(
    center: ToastCenter,
    modifier: Modifier = Modifier,
    placement: ToastPlacement = ToastPlacement.Bottom,
    width: ToastWidth? = null,
    windowInsets: WindowInsets = WindowInsets.safeDrawing,
    onTap: ((ToastMessage) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val contentObstructions = remember { ToastObstructionRegistry() }
    val enclosing = LocalToastObstructions.current
    Box(modifier) {
        CompositionLocalProvider(LocalToastObstructions provides contentObstructions, content = content)
        ToastStackImpl(
            center = center,
            modifier = Modifier.fillMaxSize(),
            placement = placement,
            width = width,
            windowInsets = windowInsets,
            onTap = onTap,
            obstructionScopes = listOfNotNull(contentObstructions, enclosing),
        )
    }
}

/**
 * A LIFO stack of toasts. Prefer [Toasts], which lays one over your content; use this
 * directly to place the stack yourself, filling the area it should hang in.
 *
 * Only `center.visibleDepth` cards are drawn; anything deeper is held in the model and
 * surfaces as the ones in front leave. The card at depth 0 is the newest, is the only one
 * that takes touches, and is the only one being timed.
 *
 * The stack runs every action the user chooses: the action's own handler, then any
 * `onToastAction` observer, then its effect, dismissing or postponing the toast. Each time
 * the stack appears it brings back the toasts postponed while it was away.
 */
@Composable
public fun ToastStack(
    center: ToastCenter,
    modifier: Modifier = Modifier,
    placement: ToastPlacement = ToastPlacement.Bottom,
    width: ToastWidth? = null,
    windowInsets: WindowInsets = WindowInsets.safeDrawing,
    onTap: ((ToastMessage) -> Unit)? = null,
) {
    ToastStackImpl(center, modifier, placement, width, windowInsets, onTap, listOfNotNull(LocalToastObstructions.current))
}

@Composable
internal fun ToastStackImpl(
    center: ToastCenter,
    modifier: Modifier,
    placement: ToastPlacement,
    width: ToastWidth?,
    windowInsets: WindowInsets,
    onTap: ((ToastMessage) -> Unit)?,
    obstructionScopes: List<ToastObstructionRegistry>,
) {
    val theme = LocalToastTheme.current
    val metrics = LocalToastMetrics.current
    val defaultRemoval = LocalToastRemoval.current
    val observer = LocalToastActionObserver.current
    val reduceMotion = rememberToastAccessibility().reduceMotion
    val density = LocalDensity.current

    /** The card lifted onto its action track by a long press, if any. */
    var liftedId by remember { mutableStateOf<String?>(null) }
    val dragPoses = remember { ToastDragPoseRegistry() }
    /** The region the stack was given, in window pixels, before keeping clear of anything. */
    var region by remember { mutableStateOf(Rect.Zero) }
    /** Cards already on screen when the stack appeared do not drop in again. */
    val initialIds = remember { center.toasts.map { it.id }.toSet() }

    StackEffects(center)

    // How far the stack moves off its edge to clear the marked views it can see.
    val frames = obstructionScopes.flatMap { it.frames.values }
    val liftPx = ToastObstructionLayout.lift(region, placement.anchor, frames)
    val obstructionLift by animateFloatAsState(
        liftPx / density.density,
        theme.stackMotion.animationSpec(reduceMotion),
        label = "toast-obstruction-lift",
    )
    val scrim by animateFloatAsState(if (liftedId == null) 0f else 0.16f, tween(300), label = "toast-scrim")

    fun tapAction(toast: ToastMessage): ToastAction? = toast.tapAction ?: onTap?.let { handler ->
        ToastAction(id = ToastAction.TAP_ID, title = ToastStrings.open, handler = { handler(it) })
    }

    // The action's own work, then the observer's, then what happens to the toast.
    fun perform(action: ToastAction, toast: ToastMessage) {
        action.handler?.invoke(toast)
        observer?.onAction(toast, action)
        // The swipe that stops the work as well as hiding the card.
        if (action.id == ToastAction.CANCEL_PROGRESS_ID) {
            center.hideAndCancel(toast.id)
            return
        }
        when (action.effect) {
            ToastAction.Effect.Dismiss -> center.dismiss(toast.id)
            ToastAction.Effect.Postpone -> center.postpone(toast.id)
        }
    }

    Box(modifier) {
        // Dims what is behind the stack while a card rides its action track. Never takes touches.
        if (scrim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim)))
        val isBottom = placement.anchor == ToastPlacement.Anchor.Bottom
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(windowInsets)
                // Measured outside the padding, so keeping clear never moves what is measured.
                .onGloballyPositioned { region = it.boundsInWindow() }
                .padding(
                    top = if (isBottom) 0.dp else theme.edgeInset + obstructionLift.dp,
                    bottom = if (isBottom) theme.edgeInset + obstructionLift.dp else 0.dp,
                ),
            contentAlignment = if (isBottom) Alignment.BottomCenter else Alignment.TopCenter,
        ) {
            // The card's own width is the layout: Fraction(1) is the full safe-area width.
            val available = maxWidth
            val cardWidth = metrics.resolvedWidth(width).resolved(available)
            CompositionLocalProvider(
                LocalToastPlacement provides placement,
                LocalToastTrackLayout provides ToastTrackLayout(cardWidth.value, available.value),
                LocalToastDragPoses provides dragPoses,
            ) {
                // Newest last; one card more than is visible, drawn invisible, so that a card
                // pushed out of the window fades there instead of vanishing.
                for (toast in center.toasts.takeLast(center.visibleDepth + 1)) {
                    key(toast.id) {
                        StackedCard(
                            center = center,
                            toast = toast,
                            placement = placement,
                            cardWidth = cardWidth.value,
                            appearsInstantly = toast.id in initialIds,
                            othersLifted = liftedId != null && liftedId != toast.id,
                            tapAction = tapAction(toast),
                            onAction = { perform(it, toast) },
                            onLiftChange = { lifted ->
                                if (lifted) {
                                    liftedId = toast.id
                                } else if (liftedId == toast.id) {
                                    liftedId = null
                                }
                                center.setLifted(liftedId)
                            },
                        )
                    }
                }
                // Cards the model has already dropped, finishing their way out.
                for (departure in center.departures) {
                    key(departure.token) {
                        Box(Modifier.zIndex((center.capacity - departure.depth) + 0.5f)) {
                            ToastDepartureGhost(
                                center = center,
                                departure = departure,
                                placement = placement,
                                defaultRemoval = defaultRemoval,
                                region = region,
                                cardWidth = cardWidth.value,
                                isTappable = departure.depth == 0 && tapAction(departure.toast) != null,
                                startPose = dragPoses.pose(departure.toast.id),
                            )
                        }
                    }
                }
            }
        }
    }
    // A stack switched away from while a card is held would leave the id behind.
    DisposableEffect(Unit) {
        onDispose { center.setLifted(null) }
    }
}

/** One live card in the pile, dressed for its depth and dropping in when it arrives. */
@Composable
private fun StackedCard(
    center: ToastCenter,
    toast: ToastMessage,
    placement: ToastPlacement,
    cardWidth: Float,
    appearsInstantly: Boolean,
    othersLifted: Boolean,
    tapAction: ToastAction?,
    onAction: (ToastAction) -> Unit,
    onLiftChange: (Boolean) -> Unit,
) {
    val theme = LocalToastTheme.current
    val metrics = LocalToastMetrics.current
    val reduceMotion = rememberToastAccessibility().reduceMotion
    val density = LocalDensity.current
    val depth = center.depth(toast) ?: 0
    val depthStyle = ToastDepthStyle(depth)
    val beyondWindow = depth >= center.visibleDepth
    val spec = theme.stackMotion.animationSpec<Float>(reduceMotion)

    val arrival = remember { Animatable(if (appearsInstantly) 1f else 0f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, spec) }
    var height by remember { mutableStateOf(0) }

    val scale by animateFloatAsState(depthStyle.scale, spec, label = "toast-depth-scale")
    val peek by animateFloatAsState(placement.peekSign * metrics.stackPeek.value * depth, spec, label = "toast-depth-peek")
    // While a card rides its track, the ones behind step out of the way.
    val opacity by animateFloatAsState(
        if (beyondWindow || (depth != 0 && othersLifted)) 0f else depthStyle.opacity,
        spec,
        label = "toast-depth-opacity",
    )
    val blur by animateFloatAsState(depthStyle.blur, spec, label = "toast-depth-blur")
    val pivotY = if (placement.anchor == ToastPlacement.Anchor.Bottom) 1f else 0f
    val edgeSign = if (placement.anchor == ToastPlacement.Anchor.Bottom) 1f else -1f

    Box(
        Modifier
            .zIndex((center.capacity - depth).toFloat())
            .width(cardWidth.dp)
            .onSizeChanged { height = it.height }
            .graphicsLayer {
                val p = arrival.value
                // Insertion drops in from the anchored edge and settles.
                val arrivalScale = if (reduceMotion) 1f else 0.92f + 0.08f * p
                val drop = if (reduceMotion) 0f else (1f - p) * (height + theme.edgeInset.toPx()) * edgeSign
                scaleX = scale * arrivalScale
                scaleY = scale * arrivalScale
                transformOrigin = TransformOrigin(0.5f, pivotY)
                translationY = peek * density.density + drop
                alpha = (opacity * p).coerceIn(0f, 1f)
            }
            // A hair of defocus on the buried cards: a cheap depth cue (Android 12 and later).
            .then(if (blur > 0f) Modifier.blur(blur.dp, BlurredEdgeTreatment.Unbounded) else Modifier),
    ) {
        ToastCardImpl(
            toast = toast,
            modifier = Modifier,
            isInteractive = depth == 0,
            tapAction = tapAction,
            onInteractionChange = center::setInteracting,
            onAction = onAction,
            onDismiss = { center.dismiss(toast.id) },
            onOwnExit = { center.beginOwnExit(toast.id) },
            onLiftChange = onLiftChange,
            progressCell = center.progressStore.cells[toast.id],
            progressActions = ToastProgressActions(
                cancel = { center.requestCancel(toast.id) },
                retry = { center.retryProgress(toast.id) },
            ),
        )
    }
}

/** Suspension, announcements and haptics: what the stack does besides drawing. */
@Composable
private fun StackEffects(center: ToastCenter) {
    val theme = LocalToastTheme.current
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current

    // Hold the countdown while the app is not in the foreground, so a toast never expires unseen.
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(lifecycle) {
        center.setSuspended(!lifecycle.isAtLeast(Lifecycle.State.RESUMED))
    }

    // The page is being opened again: drop exits that finished while it was away, so none
    // replays, then bring back what was put off until now.
    LaunchedEffect(Unit) {
        center.clearDepartures()
        center.restorePostponed()
    }

    // A batch removal is one spoken announcement, not one per card.
    val batch = center.batchAnnouncement
    LaunchedEffect(batch) {
        if (batch != null) view.announce(ToastStrings.batchDismissed(batch.count))
    }
    // Progress milestones and outcomes, spoken as they happen.
    val progressAnnouncement = center.progressAnnouncement
    LaunchedEffect(progressAnnouncement) {
        if (progressAnnouncement != null) view.announce(progressAnnouncement.text)
    }

    // The theme's haptic when a new toast becomes topmost.
    val topmost = center.topmost
    var lastTopmost by remember { mutableStateOf(topmost?.id) }
    LaunchedEffect(topmost?.id) {
        if (topmost != null && topmost.id != lastTopmost) {
            theme.feedback(topmost.status)?.let(haptics::performHapticFeedback)
        }
        lastTopmost = topmost?.id
    }
    // A card that finished in place was never a new arrival, so it feels its own.
    val outcome = center.progressOutcome
    var lastOutcome by remember { mutableStateOf(outcome) }
    LaunchedEffect(outcome) {
        if (outcome != null && outcome != lastOutcome) {
            theme.feedback(outcome.status)?.let(haptics::performHapticFeedback)
        }
        lastOutcome = outcome
    }
}

@Suppress("DEPRECATION")
private fun android.view.View.announce(text: String) {
    announceForAccessibility(text)
}
