package io.github.davidricardowilde.toastkit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Where a card is on the long-press path. */
internal enum class ToastLift {
    Resting,

    /** Riding the track, following the finger. */
    Lifted,

    /** Dropping into the action it was let go on. */
    Committing,
}

/** The colours both tracks are drawn in, worked out once per drawing. */
internal class ToastTrackPalette(
    private val palette: ToastPalette,
    private val actions: ToastSwipeActions,
    val highlight: ToastTrackHighlight,
    reduceTransparency: Boolean,
) {
    /** Translucent white, or the opaque surface when transparency is reduced. */
    val band: Color = if (reduceTransparency) palette.opaqueSurfaceFill else Color.White.copy(alpha = 0.34f)

    fun tint(side: ToastTrackSide): Color = actions.action(side)?.let { palette.actionTint(it.role) } ?: Color.Transparent

    fun strength(side: ToastTrackSide): Float {
        if (actions.action(side) == null) return 0f
        if (highlight.isLit(side)) return ToastTrackWash.ARMED_STRENGTH
        if (highlight.isDimmed(side)) return ToastTrackWash.DIMMED_STRENGTH
        return ToastTrackWash.RESTING_STRENGTH
    }

    /** A band's colour from [start]'s end (0) to [end]'s (1), each fading out at the centre. */
    fun washStops(start: ToastTrackSide, end: ToastTrackSide, fadeStart: Float, startStrength: Float, endStrength: Float): Array<Pair<Float, Color>> {
        val stops = ToastTrackWash.leadingStops(fadeStart)
        val startTint = tint(start)
        val endTint = tint(end)
        val first = stops.map { (location, strength) -> location to startTint.copy(alpha = startStrength * strength) }
        val second = stops.reversed().map { (location, strength) -> (1f - location) to endTint.copy(alpha = endStrength * strength) }
        return (first + second).toTypedArray()
    }
}

/** A dark shade of a colour, the counterpart of SwiftUI's `brightness(-0.35)`. */
private fun Color.darkened(amount: Float): Color =
    Color(red * (1f - amount), green * (1f - amount), blue * (1f - amount), alpha)

/**
 * An action's icon and title, with its subtitle beneath. A dark shade of the action's hue;
 * white once its end is lit. Once chosen, the confirmation replaces the title.
 */
@Composable
private fun ToastTrackLabel(action: ToastAction, isLit: Boolean, isChosen: Boolean, isDimmed: Boolean, palette: ToastPalette, metrics: ToastMetrics) {
    val color = if (isLit) Color.White else palette.actionTint(action.role).darkened(0.35f)
    val shadow = androidx.compose.ui.graphics.Shadow(
        color = Color.Black.copy(alpha = if (isLit) 0.35f else 0f),
        blurRadius = 4f,
    )
    Column(
        modifier = Modifier.alpha(if (isDimmed) 0.5f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            action.icon?.let { ToastIconImage(it, tint = color, size = with(metrics.actionTitleFont) { (fontSize.value * 1.1f).dp }) }
            ShrinkingText(if (isChosen) action.confirmation ?: action.title else action.title, metrics.actionTitleFont.copy(color = color, shadow = shadow))
        }
        val subtitle = action.subtitle
        if (subtitle != null && !isChosen) {
            ShrinkingText(subtitle, metrics.actionSubtitleFont.copy(color = color.copy(alpha = color.alpha * 0.8f), shadow = shadow))
        }
    }
}

/** One line that shrinks to 70% before it truncates. */
@Composable
private fun ShrinkingText(text: String, style: TextStyle) {
    BasicText(
        text = text,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.7f, maxFontSize = style.fontSize),
    )
}

/** Lays its one child out with its centre at ([x], [y]) dp, never taking more than [width]. */
@Composable
private fun CenteredAt(x: Float, y: Float, width: Dp?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxSize()) { measurables, constraints ->
        val maxWidth = width?.roundToPx()?.coerceAtLeast(0) ?: Constraints.Infinity
        val placeable = measurables.first().measure(Constraints(maxWidth = maxWidth))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place((x.dp.toPx() - placeable.width / 2f).roundToInt(), (y.dp.toPx() - placeable.height / 2f).roundToInt())
        }
    }
}

/**
 * Both tracks a long-pressed card can ride, drawn around the card's resting frame: a band
 * across for left and right, a band up and down for up and down. Hidden at rest rather
 * than absent, so it can draw out from under the card as the card lifts.
 */
@Composable
internal fun ToastActionTracks(
    geometry: ToastTrackGeometry,
    actions: ToastSwipeActions,
    armed: ToastTrackSide?,
    chosen: ToastTrackSide?,
    isShown: Boolean,
    modifier: Modifier = Modifier,
) {
    val theme = LocalToastTheme.current
    val accessibility = rememberToastAccessibility()
    val reveal by animateFloatAsState(
        if (isShown) 1f else 0f,
        theme.stackMotion.animationSpec(accessibility.reduceMotion),
        label = "toast-track-reveal",
    )
    if (reveal == 0f && !isShown) return
    val palette = ToastTrackPalette(
        rememberToastPalette(theme),
        actions,
        ToastTrackHighlight(armed, chosen),
        accessibility.reduceTransparency,
    )
    // VoiceOver's counterpart, TalkBack, reaches the actions as named actions on the card.
    Box(modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        if (actions.hasActions(ToastSwipeAxis.Horizontal)) {
            HorizontalTrack(geometry, actions, palette, chosen, reveal, theme, Modifier.graphicsLayer { translationY = geometry.trackOffset.dp.toPx() })
        }
        if (actions.hasActions(ToastSwipeAxis.Vertical)) {
            VerticalTrack(geometry, actions, palette, chosen, reveal, theme, Modifier.graphicsLayer { translationY = geometry.liftedCenterY.dp.toPx() })
        }
    }
}

@Composable
private fun animatedStrength(palette: ToastTrackPalette, side: ToastTrackSide): Float =
    animateFloatAsState(palette.strength(side), tween(180), label = "toast-track-strength").value

/**
 * The band a long-pressed card rides left and right, with an action at each end. One
 * translucent band across the stack, bent gently toward its edge. Each end carries its
 * action's colour, solid near the end and fading to nothing at the centre.
 */
@Composable
private fun HorizontalTrack(
    geometry: ToastTrackGeometry,
    actions: ToastSwipeActions,
    palette: ToastTrackPalette,
    chosen: ToastTrackSide?,
    reveal: Float,
    theme: ToastTheme,
    modifier: Modifier,
) {
    val metrics = LocalToastMetrics.current.resolved(theme)
    val colors = rememberToastPalette(theme)
    val leading = animatedStrength(palette, ToastTrackSide.Leading)
    val trailing = animatedStrength(palette, ToastTrackSide.Trailing)
    Box(modifier.requiredSize(geometry.bandWidth.dp, geometry.scaledHeight.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val path = Path()
            val segments = 48
            val half = geometry.bandWidth / 2
            for (step in 0..segments) {
                val x = -half + geometry.bandWidth * step / segments
                val point = Offset((geometry.bandWidth / 2 + x).dp.toPx(), geometry.bandY(x).dp.toPx())
                if (step == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            val stroke = Stroke(width = geometry.scaledBandThickness.dp.toPx(), join = StrokeJoin.Round)
            // Draws out from under the card toward both ends.
            drawPath(trimmed(path, 0.5f - 0.5f * reveal, 0.5f + 0.5f * reveal), palette.band, style = stroke)
            val stops = palette.washStops(ToastTrackSide.Leading, ToastTrackSide.Trailing, theme.actionFadeStart, leading, trailing)
            drawPath(path, Brush.horizontalGradient(*stops), alpha = reveal, style = stroke)
        }
        for (side in listOf(ToastTrackSide.Leading, ToastTrackSide.Trailing)) {
            val action = actions.action(side) ?: continue
            val x = geometry.labelX(side)
            CenteredAt(
                x = geometry.bandWidth / 2 + x,
                y = geometry.labelY(x),
                width = geometry.labelWidth.coerceAtLeast(0f).dp,
                modifier = Modifier.graphicsLayer {
                    alpha = reveal
                    rotationZ = Math.toDegrees(geometry.tilt(x).toDouble()).toFloat()
                },
            ) {
                ToastTrackLabel(action, palette.highlight.isLit(side), chosen == side, palette.highlight.isDimmed(side), colors, metrics)
            }
        }
    }
}

/**
 * The band a long-pressed card rides up and down. A straight band through the lifted card,
 * coloured at each end. The finger carrying the card is below it, so the labels sit beside
 * the ends instead, on the leading side, each on a small piece of band of its own.
 */
@Composable
private fun VerticalTrack(
    geometry: ToastTrackGeometry,
    actions: ToastSwipeActions,
    palette: ToastTrackPalette,
    chosen: ToastTrackSide?,
    reveal: Float,
    theme: ToastTheme,
    modifier: Modifier,
) {
    val metrics = LocalToastMetrics.current.resolved(theme)
    val colors = rememberToastPalette(theme)
    val up = animatedStrength(palette, ToastTrackSide.Up)
    val down = animatedStrength(palette, ToastTrackSide.Down)
    val length = 2 * ToastTrackGeometry.VERTICAL_REACH
    Box(modifier.requiredSize(geometry.bandWidth.dp, length.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val path = Path().apply {
                moveTo(size.width / 2, 0f)
                lineTo(size.width / 2, size.height)
            }
            val stroke = Stroke(width = geometry.scaledBandThickness.dp.toPx())
            drawPath(trimmed(path, 0.5f - 0.5f * reveal, 0.5f + 0.5f * reveal), palette.band, style = stroke)
            val stops = palette.washStops(ToastTrackSide.Up, ToastTrackSide.Down, theme.actionFadeStart, up, down)
            drawPath(path, Brush.verticalGradient(*stops), alpha = reveal, style = stroke)
        }
        for (side in listOf(ToastTrackSide.Up, ToastTrackSide.Down)) {
            val action = actions.action(side) ?: continue
            val strength = if (side == ToastTrackSide.Up) up else down
            CenteredAt(
                x = geometry.bandWidth / 2 + geometry.verticalLabelX,
                y = length / 2 + geometry.verticalLabelY(side),
                width = geometry.labelWidth.coerceAtLeast(0f).dp,
                modifier = Modifier.graphicsLayer { alpha = reveal },
            ) {
                Box(Modifier.width(geometry.labelWidth.coerceAtLeast(0f).dp), contentAlignment = Alignment.CenterEnd) {
                    Box(
                        Modifier
                            .background(palette.band, RoundedCornerShape(50))
                            .background(palette.tint(side).copy(alpha = strength), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        ToastTrackLabel(action, palette.highlight.isLit(side), chosen == side, palette.highlight.isDimmed(side), colors, metrics)
                    }
                }
            }
        }
    }
}

/** The part of [path] between [start] and [end], as fractions of its length. */
private fun trimmed(path: Path, start: Float, end: Float): Path {
    val measure = PathMeasure()
    measure.setPath(path, false)
    val length = measure.length
    val result = Path()
    if (end > start) measure.getSegment(start * length, end * length, result, true)
    return result
}
