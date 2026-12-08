package io.github.davidricardowilde.toastkit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * A stand-in for a card the model has already removed, drawn while it animates out.
 *
 * The live card is gone the moment the model drops it, so the way out is played by this
 * copy instead. It draws the card through the style in effect, with no gestures, and
 * animates one progress value from 0 to 1; [ToastDepartureFrame] turns that number into
 * travel, scale, opacity and blur.
 *
 * @param region The region the stack was given, in window pixels.
 * @param startPose Where the card was being dragged, if it was removed mid-drag. Read once.
 */
@Composable
internal fun ToastDepartureGhost(
    center: ToastCenter,
    departure: ToastDeparture,
    placement: ToastPlacement,
    defaultRemoval: ToastRemoval,
    region: Rect,
    cardWidth: Float,
    isTappable: Boolean,
    startPose: ToastDragPose,
) {
    val style = LocalToastStyle.current
    val theme = LocalToastTheme.current
    val metrics = LocalToastMetrics.current
    val resolved = metrics.resolved(theme)
    val palette = rememberToastPalette(theme)
    val reduceMotion = rememberToastAccessibility().reduceMotion
    val isRightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current

    val start = remember { startPose }
    val progress = remember { Animatable(0f) }
    // Measured once, at the first position reported.
    var cardFrame by remember { mutableStateOf<Rect?>(null) }

    val removal = departure.removal ?: defaultRemoval
    val motion = ToastDepartureMotion()
    val plan = motion.plan(removal, departure.order, departure.batchCount, reduceMotion)
    val unit = if (plan.frames.travels) removal.direction.unitVector(placement.anchor, isRightToLeft) else null
    // How far a full journey is, in pixels. The offsets are proportional to it, so a
    // measurement that arrives a frame after the animation starts is not visible.
    val distancePx = cardFrame?.let { ToastDeparturePath.distance(it, region, unit, margin = 40f * density.density) }
        ?: if (unit == null) 0f else ToastDeparturePath.FALLBACK_DISTANCE * density.density
    val depth = ToastDepthStyle(departure.depth)
    val peek = placement.peekSign * resolved.stackPeek.value * departure.depth

    LaunchedEffect(departure.token) {
        delay(plan.delay)
        val millis = plan.duration.inWholeMilliseconds.toInt().coerceAtLeast(1)
        val spec = when (plan.curve) {
            ToastDeparturePlan.Curve.Stack -> theme.stackMotion.animationSpec<Float>(reduceMotion)
            ToastDeparturePlan.Curve.Trail -> tween(millis, easing = CubicBezierEasing(0.45f, 0f, 0.85f, 0.4f))
        }
        progress.animateTo(1f, spec)
        center.finishDeparture(departure.token)
    }

    val frame = ToastDepartureFrame.sample(plan.frames, progress.value, motion.blurRamp)
    val travelPx = frame.travelFraction * distancePx + frame.extraPoints * density.density
    val pivotY = if (placement.anchor == ToastPlacement.Anchor.Bottom) 1f else 0f
    val progressConfiguration = departure.progressSnapshot?.let {
        ToastProgressConfiguration.frozen(it, departure.toast, resolved, palette.tint(departure.toast.status), reduceMotion)
    }
    val cappedDensity = Density(density.density, minOf(density.fontScale, metrics.maximumFontScale))

    // The same order the live card is dressed in: the journey, the pile's peek and scale,
    // then the drag it was in.
    Box(
        Modifier
            .width(cardWidth.dp)
            .clearAndSetSemantics {}
            .graphicsLayer {
                translationX = (unit?.dx ?: 0f) * travelPx
                translationY = (unit?.dy ?: 0f) * travelPx + peek * density.density
                val scale = depth.scale * frame.scaleFactor
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, pivotY)
                alpha = (depth.opacity * frame.opacityFactor).coerceIn(0f, 1f)
            }
            .blur((depth.blur + frame.blurDelta).dp, BlurredEdgeTreatment.Unbounded)
            .graphicsLayer {
                alpha = start.opacity
                rotationZ = start.rotationDegrees
                transformOrigin = TransformOrigin(0.5f, start.pivotY)
            }
            .graphicsLayer {
                translationX = start.x * density.density
                translationY = (start.sag + start.y) * density.density
            }
            // Measured inside the effects' layers, which do not move layout bounds.
            .onGloballyPositioned { if (cardFrame == null) cardFrame = it.boundsInWindow() },
    ) {
        CompositionLocalProvider(LocalDensity provides cappedDensity) {
            ToastCardBody(style, departure.toast, false, isTappable, resolved, progressConfiguration)
        }
    }
}
