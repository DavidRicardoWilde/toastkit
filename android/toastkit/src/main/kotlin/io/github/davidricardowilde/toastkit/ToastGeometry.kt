package io.github.davidricardowilde.toastkit

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// Pure numbers for the swipe, the long-press track, the drag pose and the pile, in dp, so
// unit tests can pin them without a view host. They match the SwiftUI kit one for one.

/** Which way a card is swiped or carried: an end of the horizontal track or of the vertical one. */
internal enum class ToastTrackSide {
    Leading, Trailing, Up, Down;

    val axis: ToastSwipeAxis get() = if (this == Leading || this == Trailing) ToastSwipeAxis.Horizontal else ToastSwipeAxis.Vertical

    /** -1 toward the leading side or up, +1 toward the trailing side or down. */
    val sign: Float get() = if (this == Leading || this == Up) -1f else 1f
}

/** The two ways a toast can be swiped. */
internal enum class ToastSwipeAxis {
    Horizontal, Vertical;

    /** The end toward negative coordinates: leading, or up. */
    val negative: ToastTrackSide get() = if (this == Horizontal) ToastTrackSide.Leading else ToastTrackSide.Up

    /** The end toward positive coordinates: trailing, or down. */
    val positive: ToastTrackSide get() = if (this == Horizontal) ToastTrackSide.Trailing else ToastTrackSide.Down

    /** The part of (x, y) that lies along this axis. */
    fun component(x: Float, y: Float): Float = if (this == Horizontal) x else y
}

/** How a quick swipe picks its axis, follows the finger and where it lands. */
internal object ToastSwipe {
    /** Travel past which letting go runs that side's action rather than springing back. */
    const val COMMIT_DISTANCE: Float = 88f

    /** Flick velocity, as projected travel, that commits even on a short drag. */
    const val FLICK_DISTANCE: Float = 220f

    /** Toward a side with no action, the card gives this share of the finger's travel… */
    const val RESISTANCE: Float = 0.18f

    /** …and never more than this, so it reads as "not this way" instead of moving. */
    const val MAX_RESISTED: Float = 24f

    /**
     * The axis a swipe moves along, settled by its first movement: with actions on one axis
     * only, that one; with both, the way the finger went further. A toast with no actions
     * at all swipes sideways, and only gives a little.
     */
    fun axis(x: Float, y: Float, actions: ToastSwipeActions): ToastSwipeAxis {
        val horizontal = actions.hasActions(ToastSwipeAxis.Horizontal)
        val vertical = actions.hasActions(ToastSwipeAxis.Vertical)
        if (horizontal != vertical) return if (vertical) ToastSwipeAxis.Vertical else ToastSwipeAxis.Horizontal
        if (!horizontal) return ToastSwipeAxis.Horizontal
        return if (abs(y) > abs(x)) ToastSwipeAxis.Vertical else ToastSwipeAxis.Horizontal
    }

    /** Where the card sits along [axis] for a finger [translation] along it. */
    fun follow(translation: Float, axis: ToastSwipeAxis, actions: ToastSwipeActions): Float {
        val side = if (translation < 0) axis.negative else axis.positive
        if (actions.action(side) != null) return translation
        return (translation * RESISTANCE).coerceIn(-MAX_RESISTED, MAX_RESISTED)
    }

    /**
     * The side a released swipe runs, or `null` to spring back. The direction comes from
     * the gesture's own travel, not its projection, so a flick that overshoots and reverses
     * still goes the way it was thrown.
     */
    fun commit(travel: Float, projected: Float, axis: ToastSwipeAxis, actions: ToastSwipeActions): ToastTrackSide? {
        if (abs(travel) < COMMIT_DISTANCE && abs(projected) < FLICK_DISTANCE) return null
        val towardNegative = if (travel == 0f) projected < 0 else travel < 0
        val side = if (towardNegative) axis.negative else axis.positive
        return if (actions.action(side) == null) null else side
    }

    /**
     * The side a card that a swipe lifted onto the track runs when let go: the end it is
     * armed toward, or, short of that, the side it was flicked toward. `null` puts it back.
     */
    fun release(
        armed: ToastTrackSide?,
        travel: Float,
        projected: Float,
        axis: ToastSwipeAxis,
        actions: ToastSwipeActions,
    ): ToastTrackSide? = armed ?: commit(travel, projected, axis, actions)
}

/** How a card at a given depth is drawn: the scale, opacity and blur of the pile. */
internal data class ToastDepthStyle(val depth: Int) {
    val scale: Float get() = 1f - 0.05f * depth
    val opacity: Float get() = 1f - 0.16f * depth

    /** A hair of defocus on buried cards, in dp. */
    val blur: Float get() = if (depth == 0) 0f else 1.4f
}

/**
 * Where a card sits while a finger drags it: the numbers the card and its stand-in share.
 */
internal data class ToastDragPose(
    val x: Float,
    val y: Float,
    /** A sideways swipe bends gently toward the stack's edge (y ≈ x² ÷ 1800, at most 160). */
    val sag: Float,
    /** Tilt following a sideways drag, mirrored for a top stack. */
    val rotationDegrees: Float,
    /** The card edge the tilt pivots off: 1 for the bottom edge, 0 for the top. */
    val pivotY: Float,
    /** Fades with travel in any direction, to no less than 35%. */
    val opacity: Float,
) {
    companion object {
        fun of(dragX: Float, dragY: Float = 0f, curve: Float, reduceMotion: Boolean): ToastDragPose = ToastDragPose(
            x = dragX,
            y = dragY,
            sag = if (reduceMotion) 0f else curve * min(dragX * dragX / 1_800f, 160f),
            rotationDegrees = if (reduceMotion) 0f else curve * dragX / 36f,
            pivotY = if (curve > 0) 1f else 0f,
            opacity = 1f - min((abs(dragX) + abs(dragY)) / 240f, 0.65f),
        )

        val Rest: ToastDragPose = of(0f, curve = 1f, reduceMotion = false)
    }
}

/**
 * Where a long-pressed card sits and travels, and where its actions are drawn. All values
 * are in dp; see the SwiftUI `ToastTrackGeometry` for the reasoning behind each number.
 */
internal data class ToastTrackGeometry(
    /** Width of the card at rest. */
    val cardWidth: Float,
    /** Width the stack draws in. The band spans all of it. */
    val availableWidth: Float,
    /** +1 for a stack on the bottom edge, -1 for one on the top. */
    val curve: Float,
    /** Scales the band, the track's height, the crest inset and the card's rise. */
    val scale: Float = 1f,
) {
    companion object {
        const val RADIUS: Float = 900f
        const val BAND_THICKNESS: Float = 72f
        const val HEIGHT: Float = 114f
        const val CREST_INSET: Float = 44f
        const val LIFT_SCALE: Float = 0.5f
        const val COMMIT_SCALE: Float = 0.12f
        const val RISE: Float = 44f
        const val LABEL_LIFT: Float = 16f
        const val ARM_DISTANCE: Float = 64f
        const val BLEED: Float = 10f
        const val LABEL_GAP_TO_CARD: Float = 4f
        const val LABEL_GAP_TO_SIDE: Float = 6f
        const val VERTICAL_REACH: Float = 104f
        const val VERTICAL_LABEL_DISTANCE: Float = 80f
        const val VERTICAL_CARRY_LIMIT: Float = 72f
        const val AXIS_LOCK: Float = 8f
        const val AXIS_SWITCH_LEAD: Float = 16f

        /**
         * The axis a lifted card is carried along for a finger translation, given the axis
         * it is on now. With actions on one axis only, that one. With both, the way the
         * finger has gone further, once it has moved [AXIS_LOCK]; after that the other axis
         * takes over only when it leads by [AXIS_SWITCH_LEAD]. `null` until then.
         */
        fun carryAxis(x: Float, y: Float, current: ToastSwipeAxis?, actions: ToastSwipeActions): ToastSwipeAxis? {
            val horizontal = actions.hasActions(ToastSwipeAxis.Horizontal)
            val vertical = actions.hasActions(ToastSwipeAxis.Vertical)
            if (horizontal != vertical) return if (vertical) ToastSwipeAxis.Vertical else ToastSwipeAxis.Horizontal
            if (!horizontal) return null
            val across = abs(x)
            val upDown = abs(y)
            return when (current) {
                ToastSwipeAxis.Horizontal ->
                    if (upDown > across + AXIS_SWITCH_LEAD) ToastSwipeAxis.Vertical else ToastSwipeAxis.Horizontal
                ToastSwipeAxis.Vertical ->
                    if (across > upDown + AXIS_SWITCH_LEAD) ToastSwipeAxis.Horizontal else ToastSwipeAxis.Vertical
                null -> when {
                    max(across, upDown) < AXIS_LOCK -> null
                    upDown > across -> ToastSwipeAxis.Vertical
                    else -> ToastSwipeAxis.Horizontal
                }
            }
        }
    }

    val scaledBandThickness: Float get() = BAND_THICKNESS * scale
    val scaledHeight: Float get() = HEIGHT * scale
    val scaledCrestInset: Float get() = CREST_INSET * scale
    val scaledRise: Float get() = RISE * scale
    val bandWidth: Float get() = availableWidth + 2 * BLEED

    /** Vertical position of the band's crest inside the track's box. */
    val crestY: Float get() = if (curve > 0) scaledCrestInset else scaledHeight - scaledCrestInset

    /** The lifted card's centre, before it is carried, relative to its resting centre. */
    val liftedCenterY: Float get() = -curve * scaledRise

    /** How far the arc has bent away from its crest at [x] from the centre. */
    fun sag(x: Float): Float {
        val reach = min(abs(x), RADIUS)
        return RADIUS - sqrt(RADIUS * RADIUS - reach * reach)
    }

    /** The band's centre line at [x] from the centre, in track-box coordinates. */
    fun bandY(x: Float): Float = crestY + curve * sag(x)

    /** Where a horizontal label sits at [x], off the band's centre line, away from the edge. */
    fun labelY(x: Float): Float = bandY(x) - curve * LABEL_LIFT

    /** The direction of the band at [x], in radians. */
    fun tilt(x: Float): Float = curve * asin((x / RADIUS).coerceIn(-1f, 1f))

    /** The lifted card's centre at [x] along the horizontal band, relative to its resting centre. */
    fun cardOffset(x: Float): Pair<Float, Float> = x to (curve * sag(x) + liftedCenterY)

    /** The lifted card's centre [y] up or down the vertical band, relative to its resting centre. */
    fun cardOffsetVertically(y: Float): Pair<Float, Float> = 0f to (liftedCenterY + y)

    /** Offset that puts the band's crest under the lifted card's centre when the track box is centred on the resting card. */
    val trackOffset: Float get() = liftedCenterY - (crestY - scaledHeight / 2)

    private val labelInner: Float get() = cardWidth * LIFT_SCALE / 2 + LABEL_GAP_TO_CARD
    private val labelOuter: Float get() = max(labelInner, availableWidth / 2 - LABEL_GAP_TO_SIDE)

    /** Distance from the centre to the middle of each label. */
    val labelCenter: Float get() = (labelInner + labelOuter) / 2

    /** Room each label has between the lifted card and the side of the stack. */
    val labelWidth: Float get() = labelOuter - labelInner

    /** Signed centre of a horizontal side's label: where the card drops when that action is chosen. */
    fun labelX(side: ToastTrackSide): Float = if (side == ToastTrackSide.Leading) -labelCenter else labelCenter

    /** Centre of the up and down labels across the stack, beside the vertical band. */
    val verticalLabelX: Float get() = -labelCenter

    /** Signed distance from the lifted card's centre to an up or down label. */
    fun verticalLabelY(side: ToastTrackSide): Float =
        if (side == ToastTrackSide.Up) -VERTICAL_LABEL_DISTANCE else VERTICAL_LABEL_DISTANCE

    /** The furthest the card can be carried sideways: just short of a label's middle. */
    val carryLimit: Float get() = max(ARM_DISTANCE, labelCenter - 10f)

    /** Where the card sits sideways for a finger translation. It does not travel toward an end with no action. */
    fun carry(translation: Float, leading: Boolean, trailing: Boolean): Float {
        val lower = if (leading) -carryLimit else 0f
        val upper = if (trailing) carryLimit else 0f
        return translation.coerceIn(lower, upper)
    }

    /** Where the card sits up or down for a finger translation. */
    fun carryVertically(translation: Float, up: Boolean, down: Boolean): Float {
        val lower = if (up) -VERTICAL_CARRY_LIMIT else 0f
        val upper = if (down) VERTICAL_CARRY_LIMIT else 0f
        return translation.coerceIn(lower, upper)
    }

    /** The end the card is armed toward at [offset] along [axis], once it has travelled far enough. */
    fun armedSide(offset: Float, axis: ToastSwipeAxis = ToastSwipeAxis.Horizontal): ToastTrackSide? = when {
        offset <= -ARM_DISTANCE -> axis.negative
        offset >= ARM_DISTANCE -> axis.positive
        else -> null
    }
}

/** The colour laid over each end of a band. */
internal object ToastTrackWash {
    const val RESTING_STRENGTH: Float = 0.45f
    const val ARMED_STRENGTH: Float = 0.9f
    const val DIMMED_STRENGTH: Float = 0.14f

    /** Smoothstep from 1 down to 0, sampled finely enough that the fade has no kink. */
    private val ramp = floatArrayOf(1f, 0.896f, 0.648f, 0.352f, 0.104f, 0f)

    /**
     * The leading end's stops, from its edge (location 0) to the centre (0.5). Solid for
     * [fadeStart] of the way in, then fades; the trailing end mirrors these about 0.5.
     */
    fun leadingStops(fadeStart: Float): List<Pair<Float, Float>> {
        val solidEnd = fadeStart.coerceIn(0f, 1f) * 0.5f
        val steps = (ramp.size - 1).toFloat()
        val stops = mutableListOf(0f to 1f)
        ramp.forEachIndexed { index, strength ->
            stops += (solidEnd + (0.5f - solidEnd) * index / steps) to strength
        }
        return stops
    }
}

/** Which ends are lit (armed or chosen), and which step back while another is. */
internal data class ToastTrackHighlight(val armed: ToastTrackSide?, val chosen: ToastTrackSide?) {
    fun isLit(side: ToastTrackSide): Boolean = armed == side || chosen == side
    fun isDimmed(side: ToastTrackSide): Boolean = !isLit(side) && (armed != null || chosen != null)
}

/** How far a stack moves off its edge to clear the views marked with `toastObstruction()`. */
internal object ToastObstructionLayout {
    /**
     * @param stack The region the stack was given, before any lift.
     * @param obstructions Marked views' bounds, in the same coordinates.
     * @return The distance to move away from the edge: zero when nothing on the stack's side
     *   reaches into it, never more than the stack's own height.
     */
    fun lift(
        stack: androidx.compose.ui.geometry.Rect,
        anchor: ToastPlacement.Anchor,
        obstructions: Collection<androidx.compose.ui.geometry.Rect>,
    ): Float {
        if (stack.width <= 0 || stack.height <= 0) return 0f
        var lift = 0f
        for (frame in obstructions) {
            if (frame.width <= 0 || frame.height <= 0 || frame.left >= stack.right || frame.right <= stack.left) continue
            when (anchor) {
                ToastPlacement.Anchor.Bottom -> {
                    if (frame.center.y <= stack.center.y) continue
                    lift = max(lift, stack.bottom - frame.top)
                }
                ToastPlacement.Anchor.Top -> {
                    if (frame.center.y >= stack.center.y) continue
                    lift = max(lift, frame.bottom - stack.top)
                }
            }
        }
        return lift.coerceIn(0f, stack.height)
    }
}
