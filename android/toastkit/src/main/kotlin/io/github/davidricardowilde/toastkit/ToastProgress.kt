package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * How far a piece of work has got. A plain value: send it from any thread.
 *
 * ```kotlin
 * handle.update(ToastProgress.fraction(0.4))
 * handle.update(ToastProgress.bytes(12_000_000, of = 30_000_000))   // "12 MB of 30 MB", 40%
 * handle.update(ToastProgress.items(3, of = 10))                    // "3 of 10", 30%
 * handle.update(ToastProgress.Indeterminate)                        // a sweeping bar, no number
 * ```
 */
@Immutable
public class ToastProgress(
    fraction: Double? = null,
    /** Units done so far. `null` when not known. */
    public val completedUnitCount: Long? = null,
    /** Units expected. `null` when the total is unknown. */
    public val totalUnitCount: Long? = null,
    public val unit: Unit = Unit.None,
    /** Replaces the generated detail line ("12 MB of 30 MB"). `null` keeps the generated one. */
    public val subtitle: String? = null,
) {
    /** 0..1, clamped. `null` means indeterminate. */
    public val fraction: Double? = fraction?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)

    /** What the unit counts measure, which decides how the detail line is worded. */
    public enum class Unit {
        /** No generated detail line; only [subtitle] is shown, if there is one. */
        None,

        /** A byte count, written the way the system writes file sizes. */
        Bytes,

        /** A count of things, such as "3 of 10". */
        Items,
    }

    /** True when there is no fraction to show. */
    public val isIndeterminate: Boolean get() = fraction == null

    /**
     * The detail line a style shows: [subtitle], or the text generated from the unit
     * counts. `null` when there is nothing to say.
     */
    public fun detailText(): String? {
        if (!subtitle.isNullOrEmpty()) return subtitle
        val completed = completedUnitCount ?: return null
        val total = totalUnitCount
        return when (unit) {
            Unit.None -> null
            Unit.Bytes -> {
                val done = ToastStrings.formatBytes(completed)
                if (total == null || total <= 0) done else ToastStrings.progressBytes(done, ToastStrings.formatBytes(total))
            }
            Unit.Items ->
                if (total == null || total <= 0) ToastStrings.formatNumber(completed) else ToastStrings.progressItems(completed, total)
        }
    }

    /** The fraction written as a whole percent, such as "42%". `null` when indeterminate. */
    internal fun percentText(): String? = fraction?.let { ToastStrings.formatPercent(it) }

    /** The fraction as a whole number of percent. Only a full bar reads 100. */
    internal val percentValue: Int?
        get() = fraction?.let { if (it >= 1) 100 else minOf(99, (it * 100).roundToInt()) }

    override fun equals(other: Any?): Boolean = other is ToastProgress && other.fraction == fraction &&
        other.completedUnitCount == completedUnitCount && other.totalUnitCount == totalUnitCount &&
        other.unit == unit && other.subtitle == subtitle

    override fun hashCode(): Int = (fraction?.hashCode() ?: 0) * 31 + (completedUnitCount?.hashCode() ?: 0)

    override fun toString(): String = "ToastProgress(fraction=$fraction, $completedUnitCount/$totalUnitCount $unit)"

    public companion object {
        /** Work of unknown length: a sweeping bar and no number. */
        public val Indeterminate: ToastProgress = ToastProgress()

        /** A fraction of the whole, such as `0.4` for 40%. */
        public fun fraction(value: Double, subtitle: String? = null): ToastProgress =
            ToastProgress(fraction = value, subtitle = subtitle)

        /**
         * Bytes done out of [of]. The fraction follows when the total is known and positive;
         * otherwise the bar is indeterminate and the detail line shows only what is done.
         */
        public fun bytes(completed: Long, of: Long?): ToastProgress = counted(completed, of, Unit.Bytes)

        /** Things done out of [of], such as "3 of 10". */
        public fun items(completed: Long, of: Long?): ToastProgress = counted(completed, of, Unit.Items)

        private fun counted(completed: Long, total: Long?, unit: Unit): ToastProgress {
            val done = maxOf(0, completed)
            if (total == null || total <= 0) return ToastProgress(completedUnitCount = done, unit = unit)
            return ToastProgress(
                fraction = done.toDouble() / total.toDouble(),
                completedUnitCount = done,
                totalUnitCount = total,
                unit = unit,
            )
        }
    }
}

/**
 * Where a progress toast is in its life.
 *
 * The `Running` payload is a snapshot taken when the phase changes, or when the bar
 * switches between indeterminate and determinate. Ticks do not rewrite it, so the stack
 * is not recomposed for every update; read the live value from [ToastProgressHandle.phase]
 * or [ToastProgressConfiguration.value].
 */
@Immutable
public sealed interface ToastProgressPhase {
    /** Work is under way. */
    public data class Running(val progress: ToastProgress) : ToastProgressPhase

    /** Cancel was requested; waiting for the work to stop. */
    public data object Cancelling : ToastProgressPhase

    /** The work finished. */
    public data object Succeeded : ToastProgressPhase

    /** The work failed. */
    public data object Failed : ToastProgressPhase

    /** The work was cancelled and the card is showing the result. */
    public data object Cancelled : ToastProgressPhase

    /** True while the work is going on: running or cancelling. */
    public val isActive: Boolean get() = this is Running || this == Cancelling

    /** True while the work runs and has not been asked to stop. */
    public val isRunning: Boolean get() = this is Running
}

/**
 * What a progress toast turns into when the work ends. Anything left `null` takes the kit's
 * default for that outcome.
 *
 * ```kotlin
 * handle.succeed(ToastProgressResult(title = "Uploaded", message = "3 photos"))
 * handle.fail(ToastProgressResult(message = "No connection")) { upload() }
 * ```
 */
@Immutable
public data class ToastProgressResult(
    /** `null` uses "Done" after success and "Couldn't finish" after failure. */
    val title: String? = null,
    val message: String? = null,
    /** `null` uses a tick after success and the error symbol after failure. */
    val icon: ToastIcon? = null,
    /** `null` uses [ToastProgressOptions.successDuration] or [ToastProgressOptions.failureDuration]. */
    val duration: ToastDuration? = null,
    /** What tapping the finished card does. */
    val tapAction: ToastAction? = null,
)

/**
 * How a progress toast behaves around the edges.
 *
 * ```kotlin
 * toasts.track(title = "Uploading", options = ToastProgressOptions(
 *     failureDuration = ToastDuration.Indefinite,
 *     confirmsCancel = true,
 * ))
 * ```
 */
@Immutable
public data class ToastProgressOptions(
    /** How long a success stays up once it is topmost. */
    val successDuration: ToastDuration = ToastDuration.Automatic,
    /** How long a failure stays up once it is topmost. Eight seconds, long enough to reach Retry. */
    val failureDuration: ToastDuration = ToastDuration.seconds(8),
    val resultWhenHidden: ResultWhenHidden = ResultWhenHidden.FailureOnly,
    val announcements: Announcements = Announcements.Milestones(),
    /** How long a cancel may take before the card gives up waiting and finishes as cancelled anyway. */
    val cancellationGrace: Duration = 10.seconds,
    /** Shows a short "Cancelled" card after a cancel instead of just removing the card. */
    val showsCancelledResult: Boolean = false,
    /** Asks for a second tap within three seconds before Cancel takes effect. TalkBack's Cancel never asks. */
    val confirmsCancel: Boolean = false,
    /** What swiping the card does while the work runs. Hides it, by default. */
    val swipeActions: ToastSwipeActions = ToastSwipeActions.progress,
) {
    /** What happens when work ends while its card is hidden. */
    public enum class ResultWhenHidden {
        /** Show the result as a new arrival, success or failure. */
        Always,

        /** Show a failure as a new arrival and let a success pass silently. The default. */
        FailureOnly,

        /** Never bring a hidden card back. */
        Never,
    }

    /** What TalkBack is told while the work runs. */
    @Immutable
    public sealed interface Announcements {
        /**
         * The start, each [step] of the way, and the outcome. Milestones are at least
         * [minimumInterval] apart, and only the front card announces them.
         */
        public data class Milestones(val step: Double = 0.25, val minimumInterval: Duration = 5.seconds) : Announcements

        /** The start and the outcome only. */
        public data object StartAndEnd : Announcements

        /** Nothing. */
        public data object None : Announcements
    }

    public companion object {
        /** The defaults. */
        public val Default: ToastProgressOptions get() = ToastProgressOptions()
    }
}

/**
 * Decides when a running progress toast speaks. Pure bookkeeping: the caller passes the
 * time in.
 */
internal class ToastProgressMilestones(step: Double = 0.25, minimumInterval: Duration = 5.seconds) {
    val step: Double = if (step.isFinite()) step.coerceIn(0.01, 1.0) else 0.25
    val minimumInterval: Duration = minimumInterval.coerceAtLeast(Duration.ZERO)

    private var announcedBoundary = 0
    private var lastAnnouncedAt: Duration? = null

    /** Records that the start was announced at [now], with the bar already at [fraction]. */
    fun began(now: Duration, fraction: Double?) {
        lastAnnouncedAt = now
        announcedBoundary = boundary(fraction) ?: 0
    }

    /** The percent to announce for this update, or `null` to stay quiet. */
    fun next(fraction: Double?, now: Duration, isFront: Boolean, isActive: Boolean): Int? {
        val boundary = boundary(fraction) ?: return null
        if (boundary < announcedBoundary) announcedBoundary = boundary
        if (!isFront || !isActive || boundary <= announcedBoundary) return null
        val last = lastAnnouncedAt
        if (last != null && now - last < minimumInterval) return null
        announcedBoundary = boundary
        lastAnnouncedAt = now
        return minOf(99, ((fraction ?: 0.0) * 100).roundToInt())
    }

    private fun boundary(fraction: Double?): Int? {
        if (fraction == null || !fraction.isFinite()) return null
        var count = kotlin.math.floor(fraction / step + 1e-9).toInt()
        while (count > 0 && count * step >= 1 - 1e-9) count -= 1
        return maxOf(0, count)
    }
}
