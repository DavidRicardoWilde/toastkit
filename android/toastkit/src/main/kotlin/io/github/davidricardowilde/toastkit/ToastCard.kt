package io.github.davidricardowilde.toastkit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs

/**
 * A single toast card: the owner of its tap, swipe and long-press gestures.
 *
 * The card draws nothing itself (its body comes from the [ToastStyle] in effect) and is
 * deliberately dumb about the stack. It knows whether it is the one the user can touch
 * ([isInteractive]) and reports back through callbacks; ordering and timing stay in
 * [ToastCenter], and running an action belongs to whoever owns the card. [ToastStack]
 * builds these for you; use one directly for a preview or a static layout.
 *
 * Gestures, on the front card:
 *
 * - **Tap** runs the tap action, if there is one.
 * - **Swipe** toward a side, or up or down, runs that direction's swipe action. The first
 *   movement picks the axis. Past 88 dp, or on a flick, the card flies off that way first;
 *   short of it, the card springs back. Toward a direction with no action it barely moves.
 * - **Press and hold** lifts the card onto a track with each swipe action drawn at its
 *   end. Carrying it 64 dp toward an end arms that action; letting go there runs it,
 *   anywhere else puts the card back.
 *
 * With [ToastSwipeHints.Immediate] in effect, a swipe does what the hold does. A card
 * outside a stack has nowhere to draw a track, so it keeps the quick swipe.
 *
 * @param isInteractive Whether the card takes touches. Only a stack's front card does.
 * @param onInteractionChange Told `true` when a gesture starts and `false` when it
 *   settles, so a countdown can pause in between.
 * @param onAction Runs the tap or swipe action the user chose. Applying its handler and
 *   effect is up to you; [ToastStack] does both.
 * @param onDismiss Removes the toast without running an action, for TalkBack's "Dismiss".
 */
@Composable
public fun ToastCard(
    toast: ToastMessage,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    onInteractionChange: (Boolean) -> Unit = {},
    onAction: (ToastAction) -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    ToastCardImpl(
        toast = toast,
        modifier = modifier,
        isInteractive = isInteractive,
        tapAction = toast.tapAction,
        onInteractionChange = onInteractionChange,
        onAction = onAction,
        onDismiss = onDismiss,
        onOwnExit = {},
        onLiftChange = {},
    )
}

/** What a touch on the card is turning out to be. */
private sealed interface ToastTouch {
    /** Lifted before the hold completed, without moving. */
    data class Released(val change: PointerInputChange) : ToastTouch

    /** Moved past the 8 dp slop. */
    data class Moved(val change: PointerInputChange) : ToastTouch

    /** The pointer went away without a release. */
    data object Lost : ToastTouch
}

@Composable
internal fun ToastCardImpl(
    toast: ToastMessage,
    modifier: Modifier,
    isInteractive: Boolean,
    tapAction: ToastAction?,
    onInteractionChange: (Boolean) -> Unit,
    onAction: (ToastAction) -> Unit,
    onDismiss: () -> Unit,
    onOwnExit: () -> Unit,
    onLiftChange: (Boolean) -> Unit,
    progressCell: ToastProgressCell? = null,
    progressActions: ToastProgressActions? = null,
) {
    val style = LocalToastStyle.current
    val theme = LocalToastTheme.current
    val metrics = LocalToastMetrics.current
    val resolved = metrics.resolved(theme)
    val palette = rememberToastPalette(theme)
    val accessibility = rememberToastAccessibility()
    val placement = LocalToastPlacement.current
    val trackLayout = LocalToastTrackLayout.current
    val dragPoses = LocalToastDragPoses.current
    val swipeHints = LocalToastSwipeHints.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val state = remember { ToastCardState(scope) }
    val isProgressActive = toast.progressPhase?.isActive == true
    val geometry = trackLayout?.let {
        ToastTrackGeometry(it.cardWidth, it.availableWidth, placement.curve, metrics.actionTrackScale)
    }
    // Everything the gesture code reads, refreshed on every composition.
    state.toast = toast
    state.isInteractive = isInteractive
    state.tapAction = tapAction
    state.theme = theme
    state.reduceMotion = accessibility.reduceMotion
    state.curve = placement.curve
    state.geometry = geometry
    state.canLift = isInteractive && geometry != null && !toast.swipeActions.isEmpty && !isProgressActive
    state.swipeLifts = swipeHints == ToastSwipeHints.Immediate && state.canLift
    state.dragPoses = dragPoses
    state.haptics = haptics
    state.onInteractionChange = onInteractionChange
    state.onAction = onAction
    state.onOwnExit = onOwnExit

    val isLifted = state.lift != ToastLift.Resting
    LaunchedEffect(isLifted) { onLiftChange(isLifted) }
    LaunchedEffect(isInteractive) {
        if (!isInteractive) {
            state.releaseAbandonedDrag()
            state.putBack()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            state.releaseAbandonedDrag()
            state.putBack()
            dragPoses?.clear(toast.id)
            if (state.lift != ToastLift.Resting) onLiftChange(false)
        }
    }

    val progress = ToastProgressConfiguration.make(
        toast = toast,
        cell = progressCell,
        actions = progressActions,
        metrics = resolved,
        tint = palette.tint(toast.status),
        reduceMotion = accessibility.reduceMotion,
        isInteractive = isInteractive,
    )
    val isTappable = isInteractive && tapAction != null

    // The long-press look: a slight give under a still finger, then half size on the track.
    val reduceMotion = accessibility.reduceMotion
    val pressScale by animateFloatAsState(
        if (state.isPressing && state.canLift && !reduceMotion) 0.97f else 1f,
        tween(450, easing = FastOutSlowInEasing),
        label = "toast-press",
    )
    val liftScale by animateFloatAsState(
        when (state.lift) {
            ToastLift.Resting -> 1f
            ToastLift.Lifted -> ToastTrackGeometry.LIFT_SCALE
            ToastLift.Committing -> ToastTrackGeometry.COMMIT_SCALE
        },
        if (state.lift == ToastLift.Committing) theme.flingMotion.animationSpec(reduceMotion) else theme.stackMotion.animationSpec(reduceMotion),
        label = "toast-lift-scale",
    )
    val liftAlpha by animateFloatAsState(
        if (state.lift == ToastLift.Committing) 0f else 1f,
        theme.flingMotion.animationSpec(reduceMotion),
        label = "toast-lift-alpha",
    )
    val liftProgress by animateFloatAsState(
        if (isLifted) 1f else 0f,
        theme.stackMotion.animationSpec(reduceMotion),
        label = "toast-lift-progress",
    )

    val density = LocalDensity.current
    val cappedDensity = Density(density.density, minOf(density.fontScale, metrics.maximumFontScale))

    Box(
        modifier = modifier
            .pointerInput(Unit) { detectToastGestures(state) }
            .then(
                if (isInteractive) {
                    Modifier.clearAndSetSemantics {
                        contentDescription = toast.message?.takeIf { it.isNotEmpty() }?.let { "${toast.title}, $it" } ?: toast.title
                        if (isTappable) {
                            role = Role.Button
                            onClick(label = tapAction?.title) {
                                tapAction?.let(onAction)
                                true
                            }
                        }
                        progress?.spokenValue?.let { stateDescription = it }
                        customActions = accessibilityActions(toast, progress, isProgressActive, onAction, onDismiss)
                    }
                } else {
                    Modifier.clearAndSetSemantics {}
                },
            ),
    ) {
        if (geometry != null && !toast.swipeActions.isEmpty) {
            ToastActionTracks(
                geometry = geometry,
                actions = toast.swipeActions,
                armed = state.armedSide,
                chosen = state.chosenSide,
                isShown = isLifted,
                modifier = Modifier.matchParentSize(),
            )
        }
        val pose = state.pose()
        // The drag's tilt pivots off the edge nearest the stack's own edge.
        Box(
            Modifier.graphicsLayer {
                alpha = if (state.isFlingingOut) state.flingAlpha.value else pose.opacity
                rotationZ = pose.rotationDegrees
                transformOrigin = TransformOrigin(0.5f, pose.pivotY)
            },
        ) {
            Box(
                Modifier.graphicsLayer {
                    translationX = pose.x * density.density
                    translationY = (pose.sag + pose.y) * density.density
                },
            ) {
                Box(
                    Modifier.graphicsLayer {
                        val scale = pressScale * liftScale
                        scaleX = scale
                        scaleY = scale
                        alpha = liftAlpha
                        val (x, y) = when {
                            geometry == null -> 0f to 0f
                            state.carryAxis == ToastSwipeAxis.Vertical -> geometry.cardOffsetVertically(state.carryY.value)
                            else -> geometry.cardOffset(state.carryX.value)
                        }
                        translationX = x * liftProgress * density.density
                        translationY = y * liftProgress * density.density
                        val tilt = if (geometry != null && state.carryAxis == ToastSwipeAxis.Horizontal && !reduceMotion) {
                            geometry.tilt(state.carryX.value)
                        } else {
                            0f
                        }
                        rotationZ = (tilt * liftProgress * 180f / PI).toFloat()
                    },
                ) {
                    CompositionLocalProvider(LocalDensity provides cappedDensity) {
                        ToastCardBody(style, toast, isLifted, isTappable, resolved, progress)
                    }
                }
            }
        }
    }
}

/** The card as the style draws it, with the fallback bar for a style that draws no progress. */
@Composable
internal fun ToastCardBody(
    style: ToastStyle,
    toast: ToastMessage,
    isLifted: Boolean,
    isTappable: Boolean,
    metrics: ToastMetrics,
    progress: ToastProgressConfiguration?,
) {
    val configuration = ToastStyleConfiguration(toast, isLifted, isTappable, metrics, progress)
    if (progress != null && !style.drawsProgress) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(metrics.progressSpacing)) {
            style.Content(configuration)
            ToastProgressAccessory(progress)
        }
    } else {
        style.Content(configuration)
    }
}

/**
 * Every action TalkBack offers by name, so a gesture is never the only way in: Dismiss
 * (left out while work runs), each swipe action, and a progress card's Cancel and Retry.
 */
private fun accessibilityActions(
    toast: ToastMessage,
    progress: ToastProgressConfiguration?,
    isProgressActive: Boolean,
    onAction: (ToastAction) -> Unit,
    onDismiss: () -> Unit,
): List<CustomAccessibilityAction> = buildList {
    if (!isProgressActive) add(CustomAccessibilityAction(ToastStrings.dismiss) { onDismiss(); true })
    val actions = toast.swipeActions
    val seen = mutableSetOf<String>()
    // Both sides can be the same action, such as a progress card's Hide.
    for (action in listOfNotNull(actions.leading, actions.trailing, actions.up, actions.down)) {
        if (seen.add(action.id)) add(CustomAccessibilityAction(action.title) { onAction(action); true })
    }
    // Cancel here never asks for confirmation: choosing a named action is deliberate.
    if (progress != null && progress.phase.isRunning && progress.isCancellationAvailable) {
        add(CustomAccessibilityAction(ToastStrings.cancel) { progress.onCancel(); true })
    }
    if (progress != null && progress.isRetryAvailable) {
        add(CustomAccessibilityAction(ToastStrings.progressRetry) { progress.onRetry(); true })
    }
}

/** A card's gesture state, and the moves the gestures make. Values are in dp. */
@Stable
internal class ToastCardState(private val scope: CoroutineScope) {
    // Refreshed on every composition.
    lateinit var toast: ToastMessage
    var isInteractive = false
    var tapAction: ToastAction? = null
    var theme: ToastTheme = ToastTheme.Standard
    var reduceMotion = false
    var curve = 1f
    var geometry: ToastTrackGeometry? = null
    var canLift = false
    var swipeLifts = false
    var dragPoses: ToastDragPoseRegistry? = null
    var haptics: HapticFeedback? = null
    var onInteractionChange: (Boolean) -> Unit = {}
    var onAction: (ToastAction) -> Unit = {}
    var onOwnExit: () -> Unit = {}

    val dragX = Animatable(0f)
    val dragY = Animatable(0f)
    val flingAlpha = Animatable(1f)
    var swipeAxis = ToastSwipeAxis.Horizontal
    var isFlingingOut by mutableStateOf(false)
    var holdsInteraction = false
    var swipeStarted = false
    var isPressing by mutableStateOf(false)

    var lift by mutableStateOf(ToastLift.Resting)
    val carryX = Animatable(0f)
    val carryY = Animatable(0f)
    var carryAxis by mutableStateOf<ToastSwipeAxis?>(null)
    var armedSide by mutableStateOf<ToastTrackSide?>(null)
    var chosenSide by mutableStateOf<ToastTrackSide?>(null)

    /** The swipe lifted the card, rather than a hold. The swipe then carries and releases it. */
    var liftedBySwipe = false

    private val actions: ToastSwipeActions get() = toast.swipeActions

    fun pose(): ToastDragPose = ToastDragPose.of(dragX.value, dragY.value, curve, reduceMotion)

    // Tap

    fun tap() {
        if (!isInteractive) return
        tapAction?.let(onAction)
    }

    // Swipe

    fun swipeMoved(x: Float, y: Float) {
        if (isFlingingOut || !isInteractive) return
        if (lift == ToastLift.Resting && !swipeStarted && swipeLifts) liftUp(bySwipe = true)
        if (liftedBySwipe) {
            carry(x, y)
            return
        }
        if (lift != ToastLift.Resting) return
        if (!swipeStarted) swipeAxis = ToastSwipe.axis(x, y, actions)
        swipeStarted = true
        if (!holdsInteraction) {
            holdsInteraction = true
            onInteractionChange(true)
        }
        val travel = ToastSwipe.follow(swipeAxis.component(x, y), swipeAxis, actions)
        scope.launch {
            if (swipeAxis == ToastSwipeAxis.Horizontal) dragX.snapTo(travel) else dragY.snapTo(travel)
            // Read once, if a batch removes this card mid-drag, to start its stand-in from here.
            dragPoses?.set(pose(), toast.id)
        }
    }

    fun swipeEnded(x: Float, y: Float, projectedX: Float, projectedY: Float) {
        if (isFlingingOut || !isInteractive) return
        if (liftedBySwipe) {
            // Not yet on an axis: let the throw pick one.
            val axis = carryAxis ?: ToastSwipe.axis(projectedX, projectedY, actions)
            release(
                ToastSwipe.release(
                    armedSide,
                    axis.component(x, y),
                    axis.component(projectedX, projectedY),
                    axis,
                    actions,
                ),
            )
            return
        }
        if (!swipeStarted || lift != ToastLift.Resting) return
        swipeStarted = false
        holdsInteraction = false
        val side = ToastSwipe.commit(swipeAxis.component(x, y), swipeAxis.component(projectedX, projectedY), swipeAxis, actions)
        val action = side?.let { actions.action(it) }
        if (side != null && action != null) {
            flingOut(side, action)
        } else {
            snapHome()
            onInteractionChange(false)
        }
    }

    private fun snapHome() {
        scope.launch { dragX.animateTo(0f, theme.snapBackMotion.animationSpec(reduceMotion)) }
        scope.launch { dragY.animateTo(0f, theme.snapBackMotion.animationSpec(reduceMotion)) }
        dragPoses?.clear(toast.id)
    }

    /**
     * Settles a drag that ended without a release: springs the card home and lowers the
     * interaction it raised. A no-op once the drag has been resolved, and during a fling.
     */
    fun releaseAbandonedDrag() {
        if (liftedBySwipe) {
            putBack()
            return
        }
        if (!holdsInteraction || isFlingingOut) return
        holdsInteraction = false
        swipeStarted = false
        snapHome()
        onInteractionChange(false)
    }

    private fun flingOut(side: ToastTrackSide, action: ToastAction) {
        isFlingingOut = true
        onOwnExit()
        onInteractionChange(true)
        val motion = theme.flingMotion
        val target = side.sign * EXIT_DISTANCE
        scope.launch { flingAlpha.snapTo(pose().opacity) }
        scope.launch {
            if (side.axis == ToastSwipeAxis.Horizontal) {
                dragX.animateTo(target, motion.animationSpec(reduceMotion))
            } else {
                dragY.animateTo(target, motion.animationSpec(reduceMotion))
            }
        }
        scope.launch { flingAlpha.animateTo(0f, tween(motion.duration.inWholeMilliseconds.toInt())) }
        // The action runs once the card has left the screen; the interaction stays raised
        // across the fling so the toast underneath does not start its countdown early.
        scope.launch {
            delay(motion.duration)
            onAction(action)
            onInteractionChange(false)
        }
    }

    // Long press

    /** Onto the track, by a hold or, with [ToastSwipeHints.Immediate], by a swipe. */
    fun liftUp(bySwipe: Boolean = false) {
        if (lift != ToastLift.Resting || !canLift || isFlingingOut) return
        swipeStarted = false
        liftedBySwipe = bySwipe
        lift = ToastLift.Lifted
        carryAxis = null
        armedSide = null
        chosenSide = null
        scope.launch { carryX.snapTo(0f) }
        scope.launch { carryY.snapTo(0f) }
        onInteractionChange(true)
        // A hold gets a thump to say it has worked; a swipe is already under way.
        if (!bySwipe) haptics?.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }

    /** Moves the lifted card along the track the finger has picked, and arms an end. */
    fun carry(x: Float, y: Float) {
        val geometry = geometry ?: return
        if (lift != ToastLift.Lifted) return
        val axis = ToastTrackGeometry.carryAxis(x, y, carryAxis, actions)
        var carriedX = 0f
        var carriedY = 0f
        val side: ToastTrackSide? = when (axis) {
            ToastSwipeAxis.Horizontal -> {
                carriedX = geometry.carry(x, actions.leading != null, actions.trailing != null)
                geometry.armedSide(carriedX)
            }
            ToastSwipeAxis.Vertical -> {
                carriedY = geometry.carryVertically(y, actions.up != null, actions.down != null)
                geometry.armedSide(carriedY, ToastSwipeAxis.Vertical)
            }
            null -> null
        }
        carryAxis = axis
        if (reduceMotion) {
            scope.launch { carryX.snapTo(carriedX) }
            scope.launch { carryY.snapTo(carriedY) }
        } else {
            scope.launch { carryX.animateTo(carriedX, CARRY_SPRING) }
            scope.launch { carryY.animateTo(carriedY, CARRY_SPRING) }
        }
        if (side == armedSide) return
        armedSide = side
        if (side != null) haptics?.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    /** Let go: into [side]'s action, or back down if there is none. */
    fun release(side: ToastTrackSide?) {
        if (lift != ToastLift.Lifted) return
        val action = side?.let { actions.action(it) }
        if (side != null && action != null) choose(action, side) else putBack()
    }

    /** Drops the card into the chosen end, confirms, then runs the action. */
    private fun choose(action: ToastAction, side: ToastTrackSide) {
        val geometry = geometry ?: return
        onOwnExit()
        liftedBySwipe = false
        lift = ToastLift.Committing
        carryAxis = side.axis
        val spec = theme.flingMotion.animationSpec<Float>(reduceMotion)
        if (side.axis == ToastSwipeAxis.Horizontal) {
            scope.launch { carryX.animateTo(geometry.labelX(side), spec) }
        } else {
            scope.launch { carryY.animateTo(geometry.verticalLabelY(side), spec) }
        }
        haptics?.performHapticFeedback(
            if (action.role == ToastAction.Role.Destructive) HapticFeedbackType.LongPress else HapticFeedbackType.Confirm,
        )
        scope.launch {
            delay(CONFIRMATION_DELAY_MS)
            chosenSide = side
            delay(REMOVAL_DELAY_MS)
            onAction(action)
            onInteractionChange(false)
        }
    }

    /** Back down to full size with nothing chosen. A no-op unless the card is lifted. */
    fun putBack() {
        if (lift != ToastLift.Lifted) return
        liftedBySwipe = false
        lift = ToastLift.Resting
        armedSide = null
        val spec = theme.stackMotion.animationSpec<Float>(reduceMotion)
        scope.launch {
            carryX.animateTo(0f, spec)
            carryAxis = null
        }
        scope.launch { carryY.animateTo(0f, spec) }
        onInteractionChange(false)
    }

    companion object {
        /** Far enough to clear the widest phone or tablet in either orientation. */
        const val EXIT_DISTANCE: Float = 1_400f

        /** How long a still finger must stay down to lift the card. */
        const val HOLD_MS: Long = 450

        /** How long the chosen action's confirmation shows before the action runs. */
        const val CONFIRMATION_DELAY_MS: Long = 200
        const val REMOVAL_DELAY_MS: Long = 700

        /** The touch slop that tells a swipe from a tap or a hold, in dp. */
        const val SLOP: Float = 8f

        /**
         * How far past the release a throw is projected, in seconds of its velocity: the
         * counterpart of SwiftUI's `predictedEndTranslation`.
         */
        const val PROJECTION_SECONDS: Float = 0.25f

        private val CARRY_SPRING = spring<Float>(dampingRatio = 1f, stiffness = ((2 * PI / 0.18) * (2 * PI / 0.18)).toFloat())
    }
}

/**
 * The card's one gesture detector: tap, swipe and press-and-hold, told apart by the first
 * 450 ms of a touch. Moving 8 dp first makes a swipe; holding still makes a lift; letting go
 * still makes a tap. Whatever the touch was, its end settles the card, so a cancelled touch
 * never leaves the countdown paused.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectToastGestures(state: ToastCardState) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!state.isInteractive || state.isFlingingOut) return@awaitEachGesture
        val pointer = down.id
        val origin = down.position
        val slop = ToastCardState.SLOP * density
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        state.isPressing = true
        try {
            var touch: ToastTouch? = withTimeoutOrNull(ToastCardState.HOLD_MS) {
                awaitTouch(pointer, origin, slop, tracker)
            }
            if (touch == null) {
                state.isPressing = false
                if (state.canLift) {
                    // The hold completed: onto the track, then carry until let go.
                    state.liftUp()
                    val end = trackPointer(pointer, tracker) { change ->
                        val (x, y) = translation(change.position - origin)
                        state.carry(x, y)
                    }
                    if (end != null) state.release(state.armedSide) else state.putBack()
                    return@awaitEachGesture
                }
                touch = awaitTouch(pointer, origin, slop, tracker)
            }
            state.isPressing = false
            when (touch) {
                is ToastTouch.Released -> {
                    // A child, such as Cancel, that took the tap keeps it.
                    if (!touch.change.isConsumed && state.tapAction != null) {
                        touch.change.consume()
                        state.tap()
                    }
                }
                is ToastTouch.Moved -> {
                    touch.change.consume()
                    val start = translation(touch.change.position - origin)
                    state.swipeMoved(start.first, start.second)
                    val end = trackPointer(pointer, tracker) { change ->
                        val (x, y) = translation(change.position - origin)
                        state.swipeMoved(x, y)
                    }
                    if (end != null) {
                        val (x, y) = translation(end.position - origin)
                        val velocity = tracker.calculateVelocity()
                        val projectedX = x + velocity.x / density * ToastCardState.PROJECTION_SECONDS
                        val projectedY = y + velocity.y / density * ToastCardState.PROJECTION_SECONDS
                        state.swipeEnded(x, y, projectedX, projectedY)
                    } else {
                        state.releaseAbandonedDrag()
                    }
                }
                ToastTouch.Lost -> Unit
            }
        } finally {
            state.isPressing = false
        }
    }
}

/** Waits for the first thing a touch does: a release, a move past [slop], or vanishing. */
private suspend fun AwaitPointerEventScope.awaitTouch(
    pointer: PointerId,
    origin: Offset,
    slop: Float,
    tracker: VelocityTracker,
): ToastTouch {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointer } ?: return ToastTouch.Lost
        tracker.addPosition(change.uptimeMillis, change.position)
        if (!change.pressed) return ToastTouch.Released(change)
        if ((change.position - origin).getDistance() > slop) return ToastTouch.Moved(change)
    }
}

/**
 * Follows [pointer] until it lifts, handing each move to [onMove] and consuming it so a
 * scroll behind the card does not also move. Returns the release, or `null` if the
 * pointer was lost.
 */
private suspend fun AwaitPointerEventScope.trackPointer(
    pointer: PointerId,
    tracker: VelocityTracker,
    onMove: (PointerInputChange) -> Unit,
): PointerInputChange? {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointer } ?: return null
        tracker.addPosition(change.uptimeMillis, change.position)
        change.consume()
        if (!change.pressed) return change
        onMove(change)
    }
}

/** A translation in pixels, as dp. */
private fun AwaitPointerEventScope.translation(offset: Offset): Pair<Float, Float> = (offset.x / density) to (offset.y / density)
