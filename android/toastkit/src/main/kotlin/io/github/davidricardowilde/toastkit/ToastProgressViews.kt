package io.github.davidricardowilde.toastkit

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * What a [ToastStyle] draws a progress toast from.
 *
 * [ToastStyleConfiguration.progress] is `null` for an ordinary toast, and for a progress
 * toast that has finished, other than a failure that offers Retry. Lay the ready-made parts
 * out ([Bar], [CancelButton], [RetryButton]), or draw your own from the values.
 *
 * A style that does not set [ToastStyle.drawsProgress] still gets a bar and a button,
 * added under whatever it draws.
 *
 * @property phase Where the toast is in its life.
 * @property value The latest progress. Unlike the payload of [phase], it moves with every update.
 * @property detail The line under the title, such as "12 MB of 30 MB" or "Cancelling…".
 *   `null` when there is nothing to say, or when the [ToastMetrics] hide the line.
 * @property percent The fraction as a whole percent, such as "42%". `null` while indeterminate.
 * @property isCancellationAvailable Cancel can be offered: the work is under way and a way
 *   to stop it exists.
 * @property isRetryAvailable Retry can be offered: the work failed and can be started again.
 */
@Immutable
public class ToastProgressConfiguration internal constructor(
    public val phase: ToastProgressPhase,
    public val value: ToastProgress,
    public val detail: String?,
    public val percent: String?,
    public val isCancellationAvailable: Boolean,
    public val isRetryAvailable: Boolean,
    internal val metrics: ToastMetrics,
    internal val tint: Color,
    internal val confirmsCancel: Boolean,
    internal val isInteractive: Boolean,
    /** What TalkBack reads as the card's value, such as "42%, 12 MB of 30 MB". */
    internal val spokenValue: String?,
    internal val onCancel: () -> Unit,
    internal val onRetry: () -> Unit,
) {
    /** The progress bar, indeterminate while the work winds down after a cancel. */
    @Composable
    public fun Bar(modifier: Modifier = Modifier) {
        ToastProgressBarImpl(
            value = if (phase == ToastProgressPhase.Cancelling) null else value.fraction,
            metrics = metrics,
            tint = tint,
            modifier = modifier,
        )
    }

    /** The Cancel button, or nothing when cancelling is not available. */
    @Composable
    public fun CancelButton(modifier: Modifier = Modifier) {
        if (!isCancellationAvailable) return
        ToastProgressButton(ToastProgressButtonKind.Cancel, phase, metrics.progressButtonSide, tint, confirmsCancel, isInteractive, onCancel, modifier)
    }

    /** The Retry button, or nothing when retrying is not available. */
    @Composable
    public fun RetryButton(modifier: Modifier = Modifier) {
        if (!isRetryAvailable) return
        ToastProgressButton(ToastProgressButtonKind.Retry, phase, metrics.progressButtonSide, tint, false, isInteractive, onRetry, modifier)
    }

    internal companion object {
        /**
         * The configuration for a live card, or `null` when the card draws no progress: the
         * work has finished, or it failed and cannot be retried.
         */
        fun make(
            toast: ToastMessage,
            cell: ToastProgressCell?,
            actions: ToastProgressActions?,
            metrics: ToastMetrics,
            tint: Color,
            reduceMotion: Boolean,
            isInteractive: Boolean,
        ): ToastProgressConfiguration? {
            val phase = toast.progressPhase ?: return null
            val canRetry = cell?.canRetry ?: false
            when (phase) {
                is ToastProgressPhase.Running, ToastProgressPhase.Cancelling -> Unit
                ToastProgressPhase.Failed -> if (!canRetry) return null
                ToastProgressPhase.Succeeded, ToastProgressPhase.Cancelled -> return null
            }
            var value = cell?.value ?: ToastProgress.Indeterminate
            if (cell == null && phase is ToastProgressPhase.Running) value = phase.progress
            val canCancel = (cell?.canCancel ?: false) && phase.isActive && actions != null
            return ToastProgressConfiguration(
                phase = phase,
                value = value,
                detail = detailString(phase, value, metrics, reduceMotion),
                percent = value.percentText(),
                isCancellationAvailable = canCancel,
                isRetryAvailable = phase == ToastProgressPhase.Failed && canRetry && actions != null,
                metrics = metrics,
                tint = tint,
                confirmsCancel = cell?.confirmsCancel ?: false,
                isInteractive = isInteractive,
                spokenValue = spokenValue(phase, value),
                onCancel = actions?.cancel ?: {},
                onRetry = actions?.retry ?: {},
            )
        }

        /** For a departing card's stand-in: frozen where the bar stood, with no actions. */
        fun frozen(
            snapshot: ToastProgress,
            toast: ToastMessage,
            metrics: ToastMetrics,
            tint: Color,
            reduceMotion: Boolean,
        ): ToastProgressConfiguration {
            val phase = toast.progressPhase ?: ToastProgressPhase.Running(snapshot)
            return ToastProgressConfiguration(
                phase = phase,
                value = snapshot,
                detail = detailString(phase, snapshot, metrics, reduceMotion),
                percent = snapshot.percentText(),
                isCancellationAvailable = false,
                isRetryAvailable = false,
                metrics = metrics,
                tint = tint,
                confirmsCancel = false,
                isInteractive = false,
                spokenValue = null,
                onCancel = {},
                onRetry = {},
            )
        }

        private fun detailString(
            phase: ToastProgressPhase,
            value: ToastProgress,
            metrics: ToastMetrics,
            reduceMotion: Boolean,
        ): String? {
            if (metrics.progressDetailLineLimit == 0) return null
            return when (phase) {
                ToastProgressPhase.Cancelling -> ToastStrings.progressCancelling
                is ToastProgressPhase.Running -> {
                    val text = value.detailText()
                    // A static or absent sweep says nothing about activity, so the words do.
                    if (value.isIndeterminate && (text == null || reduceMotion)) ToastStrings.progressInProgress else text
                }
                else -> null
            }
        }

        private fun spokenValue(phase: ToastProgressPhase, value: ToastProgress): String? = when (phase) {
            ToastProgressPhase.Cancelling -> ToastStrings.progressCancelling
            is ToastProgressPhase.Running -> {
                val parts = listOfNotNull(value.percentText(), value.detailText())
                if (parts.isEmpty()) ToastStrings.progressInProgress else parts.joinToString(", ")
            }
            else -> null
        }
    }
}

/** What a progress card's buttons do, handed in by the stack. */
internal class ToastProgressActions(val cancel: () -> Unit, val retry: () -> Unit)

/**
 * A thin progress bar in the kit's look: a capsule track with a capsule fill.
 *
 * Determinate when [value] is a fraction, and a sweeping segment when it is `null`. With
 * animations turned off the fill follows the value without animating, and an indeterminate
 * bar is a static, half-opaque track. The bar is hidden from TalkBack, because the card it
 * sits in carries the value.
 *
 * @param value How far along, 0..1. `null` for work of unknown length.
 * @param metrics Gives the bar's height, [ToastMetrics.progressBarHeight].
 * @param color The fill. The device's accent colour by default.
 */
@Composable
public fun ToastProgressBar(
    value: Double?,
    modifier: Modifier = Modifier,
    metrics: ToastMetrics = ToastMetrics.Regular,
    color: Color = Color.Unspecified,
) {
    val tint = if (color == Color.Unspecified) {
        rememberToastPalette(LocalToastTheme.current).tint(ToastStatus.Notification)
    } else {
        color
    }
    ToastProgressBarImpl(value, metrics, tint, modifier)
}

@Composable
internal fun ToastProgressBarImpl(value: Double?, metrics: ToastMetrics, tint: Color, modifier: Modifier = Modifier) {
    val reduceMotion = rememberToastAccessibility().reduceMotion
    val fraction = value?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)?.toFloat()
    val animated by animateFloatAsState(
        targetValue = fraction ?: 0f,
        animationSpec = if (reduceMotion) snap() else tween(200, easing = LinearEasing),
        label = "toast-progress",
    )
    val sweep = if (fraction == null && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "toast-sweep")
        // A segment about 30% of the track, crossing it once every 1.4 seconds.
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1_400, easing = LinearEasing), RepeatMode.Restart),
            label = "toast-sweep-position",
        ).value
    } else {
        0f
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(metrics.progressBarHeight)
            .clearAndSetSemantics {},
    ) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(tint.copy(alpha = 0.2f), cornerRadius = radius)
        when {
            fraction != null -> drawRoundRect(tint, size = Size(size.width * animated, size.height), cornerRadius = radius)
            reduceMotion -> drawRoundRect(tint.copy(alpha = 0.5f), cornerRadius = radius)
            else -> {
                val segment = size.width * 0.3f
                val x = -segment + (size.width + segment) * sweep
                val left = x.coerceAtLeast(0f)
                val right = (x + segment).coerceAtMost(size.width)
                if (right > left) {
                    drawRoundRect(tint, topLeft = Offset(left, 0f), size = Size(right - left, size.height), cornerRadius = radius)
                }
            }
        }
    }
}

internal enum class ToastProgressButtonKind { Cancel, Retry }

/**
 * The round Cancel and Retry button a progress card carries. It owns the "tap again" state
 * itself, because a style has nowhere to keep state.
 */
@Composable
internal fun ToastProgressButton(
    kind: ToastProgressButtonKind,
    phase: ToastProgressPhase,
    side: Dp,
    tint: Color,
    confirmsCancel: Boolean,
    isInteractive: Boolean,
    action: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isArmed by remember { mutableStateOf(false) }
    // How long the first tap of a confirmed cancel stays armed.
    LaunchedEffect(isArmed) {
        if (isArmed) {
            delay(3_000)
            isArmed = false
        }
    }
    // The work is stopping, so Cancel has nothing left to do.
    val isWinding = kind == ToastProgressButtonKind.Cancel && phase == ToastProgressPhase.Cancelling
    Box(
        modifier = modifier
            // The smallest tappable side Android asks for.
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = isInteractive && !isWinding,
            ) {
                if (kind == ToastProgressButtonKind.Cancel && confirmsCancel && !isArmed) {
                    isArmed = true
                } else {
                    isArmed = false
                    action()
                }
            }
            // The card reaches TalkBack as one element; Cancel and Retry are its named actions.
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (isArmed) {
            Box(
                Modifier
                    .height(side)
                    .background(tint.copy(alpha = 0.18f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                ToastText(
                    ToastStrings.progressConfirmCancel,
                    ToastMetrics.caption2.copy(fontWeight = FontWeight.SemiBold),
                    tint,
                    1,
                )
            }
        } else {
            Box(
                Modifier
                    .size(side)
                    .alpha(if (isWinding) 0.4f else 1f)
                    .background(tint.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                ToastIconImage(
                    ToastIcon.Vector(if (kind == ToastProgressButtonKind.Cancel) ToastSymbols.Close else ToastSymbols.Retry),
                    tint = tint,
                    size = side * 0.46f,
                )
            }
        }
    }
}
