package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * How a card leaves when code removes it.
 *
 * ```kotlin
 * toasts.dismissAll(removal = ToastRemoval.trail())           // staggered, toward the edge
 * toasts.dismiss(group = upload, removal = ToastRemoval.slide(ToastRemovalDirection.Trailing))
 * ```
 *
 * [Fade] is the default. With animations turned off in the system settings, every removal
 * is a cross-fade. A card the user swipes away, or one they choose an action for, keeps its
 * own exit whatever is asked for here.
 */
@Immutable
public class ToastRemoval private constructor(
    internal val kind: Kind,
    internal val direction: ToastRemovalDirection,
) {
    internal enum class Kind { Fade, Slide, Trail }

    override fun equals(other: Any?): Boolean =
        other is ToastRemoval && other.kind == kind && other.direction == direction

    override fun hashCode(): Int = 31 * kind.hashCode() + direction.hashCode()
    override fun toString(): String = "ToastRemoval.$kind($direction)"

    public companion object {
        /** The card dissolves where it stands. The default; a direction does not apply. */
        public val Fade: ToastRemoval = ToastRemoval(Kind.Fade, ToastRemovalDirection.InPlace)

        /** The card slides off in [direction] while fading, all departing cards together. */
        public fun slide(direction: ToastRemovalDirection = ToastRemovalDirection.TowardAnchor): ToastRemoval =
            ToastRemoval(Kind.Slide, direction)

        /**
         * The card winds up slightly, then leaves in [direction], shrinking and blurring,
         * front card first with the others following a beat behind. The whole batch takes
         * well under a second however many cards there are.
         */
        public fun trail(direction: ToastRemovalDirection = ToastRemovalDirection.TowardAnchor): ToastRemoval =
            ToastRemoval(Kind.Trail, direction)
    }
}

/**
 * Which way departing cards travel. [Leading] and [Trailing] follow the layout direction;
 * [degrees] and [vector] are physical and are never mirrored. Cards travel far enough to
 * leave the region the stack was given.
 */
@Immutable
public sealed interface ToastRemovalDirection {
    /** No travel: the card fades where it stands. */
    public data object InPlace : ToastRemovalDirection

    /** Toward the edge the stack hangs from. */
    public data object TowardAnchor : ToastRemovalDirection

    /** Away from the edge the stack hangs from. */
    public data object AwayFromAnchor : ToastRemovalDirection

    /** Up the screen. */
    public data object Top : ToastRemovalDirection

    /** Down the screen. */
    public data object Bottom : ToastRemovalDirection

    /** Toward the leading edge: left in a left-to-right layout. */
    public data object Leading : ToastRemovalDirection

    /** Toward the trailing edge: right in a left-to-right layout. */
    public data object Trailing : ToastRemovalDirection

    /** An angle; see [degrees]. */
    public data class Degrees internal constructor(val degrees: Double) : ToastRemovalDirection

    /** A vector; see [vector]. */
    public data class Vector internal constructor(val dx: Double, val dy: Double) : ToastRemovalDirection

    public companion object {
        /**
         * An angle in degrees. 0° points right and angles increase clockwise on screen, so
         * 90° points down and −90° points up. A value that is not finite means [InPlace].
         */
        public fun degrees(degrees: Double): ToastRemovalDirection =
            if (degrees.isFinite()) Degrees(degrees) else InPlace

        /**
         * A direction given as a vector in screen space, where y grows downward. Only its
         * direction matters; a zero vector means no travel.
         */
        public fun vector(dx: Double, dy: Double): ToastRemovalDirection =
            if (dx.isFinite() && dy.isFinite()) Vector(dx, dy) else InPlace
    }
}

/** A unit direction in screen space. */
internal data class ToastVector(val dx: Float, val dy: Float)

/** The unit vector the card travels along, or `null` for no travel. */
internal fun ToastRemovalDirection.unitVector(
    anchor: ToastPlacement.Anchor,
    isRightToLeft: Boolean,
): ToastVector? {
    val raw: Pair<Double, Double> = when (this) {
        ToastRemovalDirection.InPlace -> return null
        ToastRemovalDirection.TowardAnchor -> 0.0 to (if (anchor == ToastPlacement.Anchor.Bottom) 1.0 else -1.0)
        ToastRemovalDirection.AwayFromAnchor -> 0.0 to (if (anchor == ToastPlacement.Anchor.Bottom) -1.0 else 1.0)
        ToastRemovalDirection.Top -> 0.0 to -1.0
        ToastRemovalDirection.Bottom -> 0.0 to 1.0
        ToastRemovalDirection.Leading -> (if (isRightToLeft) 1.0 else -1.0) to 0.0
        ToastRemovalDirection.Trailing -> (if (isRightToLeft) -1.0 else 1.0) to 0.0
        is ToastRemovalDirection.Degrees -> {
            val radians = degrees * Math.PI / 180
            cos(radians) to sin(radians)
        }
        is ToastRemovalDirection.Vector -> {
            val length = hypot(dx, dy)
            if (!(length > 0) || !length.isFinite()) return null
            dx / length to dy / length
        }
    }
    return ToastVector(snapped(raw.first), snapped(raw.second))
}

/** Rounding error from cos/sin must not leave a stray 6e-17 on an axis. */
private fun snapped(component: Double): Float = if (abs(component) < 1e-9) 0f else component.toFloat()

/** How far a card travels to leave the region the stack was given. */
internal object ToastDeparturePath {
    /** What an unmeasured region falls back to: the same as the swipe's exit distance, in px. */
    const val FALLBACK_DISTANCE: Float = 1_400f

    /**
     * The travel along [along] for [card] to clear [region], taking the smallest result over
     * the axes that move, plus [margin]. Zero when the card does not move, and the fallback
     * when the region has not been measured. Rects are `left, top, right, bottom`.
     */
    fun distance(
        card: androidx.compose.ui.geometry.Rect,
        region: androidx.compose.ui.geometry.Rect,
        along: ToastVector?,
        margin: Float = 40f,
    ): Float {
        if (along == null) return 0f
        if (region == androidx.compose.ui.geometry.Rect.Zero) return FALLBACK_DISTANCE
        var best: Float? = null
        fun consider(candidate: Float) {
            best = best?.let { minOf(it, candidate) } ?: candidate
        }
        if (along.dx > 0) consider((region.right - card.left) / along.dx)
        else if (along.dx < 0) consider((card.right - region.left) / -along.dx)
        if (along.dy > 0) consider((region.bottom - card.top) / along.dy)
        else if (along.dy < 0) consider((card.bottom - region.top) / -along.dy)
        val result = best ?: return 0f
        return maxOf(0f, result) + margin
    }
}
