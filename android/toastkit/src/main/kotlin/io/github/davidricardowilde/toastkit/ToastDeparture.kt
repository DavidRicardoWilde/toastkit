package io.github.davidricardowilde.toastkit

import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * A card that has left the model but is still being drawn, on its way out.
 *
 * [ToastCenter] records one for each visible card a removal takes, and the stack draws a
 * stand-in for it until the animation finishes.
 */
internal data class ToastDeparture(
    val toast: ToastMessage,
    /** Depth the card had in the stack just before it left. 0 is the front. */
    val depth: Int,
    /** Position among the cards leaving together, front card first. */
    val order: Int,
    /** How many cards leave together. */
    val batchCount: Int,
    /** What was asked for. `null` means the stack's default. */
    val removal: ToastRemoval?,
    val departedAt: Duration,
    /** Where a running progress card's bar stood as it left. `null` for any other card. */
    val progressSnapshot: ToastProgress?,
    /** Names this departure alone: a toast dismissed twice has two departures with one id. */
    val token: String = UUID.randomUUID().toString(),
) {
    companion object {
        /**
         * The departures for the cards of [toasts] (oldest first) that [removing] takes:
         * front to back, only cards that are visible and not animating their own exit.
         */
        fun plan(
            removing: Set<String>,
            toasts: List<ToastMessage>,
            visibleDepth: Int,
            removal: ToastRemoval?,
            excluding: Set<String>,
            at: Duration,
            progress: (String) -> ToastProgress? = { null },
        ): List<ToastDeparture> {
            val leaving = mutableListOf<Pair<ToastMessage, Int>>()
            for (index in toasts.indices.reversed()) {
                val toast = toasts[index]
                val depth = toasts.size - 1 - index
                if (depth < visibleDepth && toast.id in removing && toast.id !in excluding) {
                    leaving += toast to depth
                }
            }
            return leaving.mapIndexed { order, (toast, depth) ->
                ToastDeparture(
                    toast = toast,
                    depth = depth,
                    order = order,
                    batchCount = leaving.size,
                    removal = removal,
                    departedAt = at,
                    progressSnapshot = if (toast.progressPhase?.isActive == true) progress(toast.id) else null,
                )
            }
        }
    }
}

/** A batch removal for the stack to announce. The serial makes two equal batches both heard. */
internal data class ToastBatchAnnouncement(val count: Int, val serial: Int)

/** The timing and shape of a removal animation, with no Compose in it. */
internal data class ToastDepartureMotion(
    /** One card's time to leave. */
    val cardDuration: Duration = 320.milliseconds,
    /** Most time a whole batch may take, first card to last. */
    val cap: Duration = 600.milliseconds,
    /** Longest gap between one card starting and the next. */
    val maxStagger: Duration = 55.milliseconds,
    /** Whether the departing card blurs as it goes. */
    val blurRamp: Boolean = true,
) {
    /** Gap between one card starting and the next, so the batch never passes [cap]. */
    fun stagger(count: Int): Duration {
        if (count <= 1) return Duration.ZERO
        val fit = (cap - cardDuration) / (count - 1)
        return minOf(maxStagger, fit).coerceAtLeast(Duration.ZERO)
    }

    /** Time card number [order] (0 is the front) waits before it starts. */
    fun delay(order: Int, count: Int): Duration = stagger(count) * maxOf(0, order)

    fun plan(removal: ToastRemoval, order: Int, count: Int, reduceMotion: Boolean): ToastDeparturePlan {
        if (reduceMotion) return ToastDeparturePlan(Duration.ZERO, cardDuration, ToastDeparturePlan.Curve.Stack, ToastDepartureFrame.Kind.Reduced)
        return when (removal.kind) {
            ToastRemoval.Kind.Fade -> ToastDeparturePlan(Duration.ZERO, cardDuration, ToastDeparturePlan.Curve.Stack, ToastDepartureFrame.Kind.Fade)
            ToastRemoval.Kind.Slide -> ToastDeparturePlan(Duration.ZERO, cardDuration, ToastDeparturePlan.Curve.Trail, ToastDepartureFrame.Kind.Slide)
            ToastRemoval.Kind.Trail -> ToastDeparturePlan(delay(order, count), cardDuration, ToastDeparturePlan.Curve.Trail, ToastDepartureFrame.Kind.Trail)
        }
    }
}

/** When one stand-in card starts, which curve drives it and what shape it follows. */
internal data class ToastDeparturePlan(
    val delay: Duration,
    val duration: Duration,
    val curve: Curve,
    val frames: ToastDepartureFrame.Kind,
) {
    enum class Curve {
        /** The theme's stack motion. */
        Stack,

        /** A fixed ease-in curve: slow to start, quick to leave. */
        Trail,
    }
}

/** One sample of a departing card's keyframe table. */
internal data class ToastDepartureFrame(
    val travelFraction: Float,
    /** Extra travel on top: the trail's small step back before it leaves. */
    val extraPoints: Float,
    val opacityFactor: Float,
    val scaleFactor: Float,
    /** Blur added to the card's own, in dp. */
    val blurDelta: Float,
) {
    enum class Kind {
        Fade, Reduced, Slide, Trail;

        val travels: Boolean get() = this == Slide || this == Trail
    }

    companion object {
        private val times = floatArrayOf(0f, 0.15f, 0.45f, 0.75f, 1f)
        private val travel = floatArrayOf(0f, 0f, 0.3f, 0.7f, 1f)
        private val wind = floatArrayOf(0f, -8f, 0f, 0f, 0f)
        private val opacity = floatArrayOf(1f, 1f, 0.85f, 0.4f, 0f)
        private val scale = floatArrayOf(1f, 1.02f, 0.96f, 0.90f, 0.85f)
        private val blur = floatArrayOf(0f, 0f, 2f, 6f, 10f)

        /** The frame at [progress], clamped to 0..1 so an overshooting spring cannot bring a card back. */
        fun sample(kind: Kind, progress: Float, blurRamp: Boolean): ToastDepartureFrame {
            val t = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
            return when (kind) {
                Kind.Fade, Kind.Reduced -> ToastDepartureFrame(0f, 0f, 1f - t, 1f, 0f)
                Kind.Slide, Kind.Trail -> {
                    val isTrail = kind == Kind.Trail
                    ToastDepartureFrame(
                        travelFraction = interpolate(travel, t),
                        extraPoints = if (isTrail) interpolate(wind, t) else 0f,
                        opacityFactor = interpolate(opacity, t),
                        scaleFactor = interpolate(scale, t),
                        blurDelta = if (isTrail && blurRamp) interpolate(blur, t) else 0f,
                    )
                }
            }
        }

        private fun interpolate(values: FloatArray, t: Float): Float {
            for (index in 1 until times.size) {
                if (t <= times[index]) {
                    val span = times[index] - times[index - 1]
                    val fraction = (t - times[index - 1]) / span
                    return values[index - 1] + (values[index] - values[index - 1]) * fraction
                }
            }
            return values.last()
        }
    }
}
