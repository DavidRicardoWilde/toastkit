package io.github.davidricardowilde.toastkit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * How a toast card is drawn.
 *
 * The kit's composables own behaviour only (stacking, timing, gestures, the long-press
 * track, accessibility) and draw nothing of their own. Every pixel of a card comes from the
 * style in effect. Two styles ship:
 *
 * - [GlassToastStyle] ([ToastStyle.Glass]): a translucent pane tinted by status, with a
 *   glyph chip. The default, tuned through [ToastTheme].
 * - [PlainToastStyle] ([ToastStyle.Plain]): icon, title and message with no surface at
 *   all, the unstyled starting point for your own.
 *
 * Write your own by laying out the configuration's parts:
 *
 * ```kotlin
 * object BannerToastStyle : ToastStyle {
 *     @Composable
 *     override fun Content(configuration: ToastStyleConfiguration) {
 *         Row(
 *             Modifier.fillMaxWidth()
 *                 .background(Color(0xFF5856D6), RoundedCornerShape(14.dp))
 *                 .padding(14.dp),
 *             horizontalArrangement = Arrangement.spacedBy(12.dp),
 *         ) {
 *             ToastIconImage(configuration.icon, tint = Color.White)
 *             Column {
 *                 Text(configuration.title, color = Color.White, fontWeight = FontWeight.Bold)
 *                 configuration.message?.let { Text(it, color = Color.White) }
 *             }
 *         }
 *     }
 * }
 *
 * ToastEnvironment(style = BannerToastStyle) { Toasts(toasts) { MyScreen() } }
 * ```
 *
 * A style draws the card at rest and while it rides the long-press track
 * ([ToastStyleConfiguration.isLifted]); the kit scales, moves and turns whatever the style
 * draws. Fill the width you are given: the stack sets each card's width.
 */
@Stable
public interface ToastStyle {
    /** The card for one toast. */
    @Composable
    public fun Content(configuration: ToastStyleConfiguration)

    /**
     * Whether the style lays out [ToastStyleConfiguration.progress] itself. When it does
     * not, which is the default, the kit adds a bar and a button under what the style
     * draws, so a progress toast is never left without them.
     */
    public val drawsProgress: Boolean get() = false

    public companion object {
        /** A translucent pane tinted by status. The default. */
        public val Glass: ToastStyle get() = GlassToastStyle

        /** No surface at all: the unstyled starting point. */
        public val Plain: ToastStyle get() = PlainToastStyle
    }
}

/**
 * What a [ToastStyle] draws a card from.
 *
 * @property toast The toast being drawn, for anything the parts below do not cover.
 * @property icon The toast's icon: its own, or its status's symbol.
 * @property message `null` when the toast has none.
 * @property isLifted True while a long press has lifted the card onto its action track.
 *   The kit shrinks the card to half size; a style may also thin its surface so the track
 *   shows through, as [GlassToastStyle] does.
 * @property isTappable True when tapping the card runs an action, so a style can hint at it.
 * @property metrics The sizes in effect, with any title font, message font, corner radius
 *   or content padding the [ToastTheme] sets explicitly laid over them.
 * @property progress The bar, the detail line and the buttons of a progress toast. `null`
 *   for any other toast, and for a progress toast that has finished, except a failure that
 *   offers Retry. Draw it only if the style sets [ToastStyle.drawsProgress].
 */
@Immutable
public class ToastStyleConfiguration internal constructor(
    public val toast: ToastMessage,
    public val isLifted: Boolean,
    public val isTappable: Boolean,
    public val metrics: ToastMetrics = ToastMetrics.Regular,
    public val progress: ToastProgressConfiguration? = null,
) {
    public val icon: ToastIcon = toast.icon ?: ToastIcon.Vector(ToastSymbols.forStatus(toast.status))
    public val title: String get() = toast.title
    public val message: String? = toast.message?.takeIf { it.isNotEmpty() }
    public val status: ToastStatus get() = toast.status
}

/**
 * Draws a [ToastIcon], tinted with [tint].
 *
 * @param size The icon's side. 20 dp by default.
 */
@Composable
public fun ToastIconImage(
    icon: ToastIcon,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    size: Dp = 20.dp,
    contentDescription: String? = null,
) {
    val painter = when (icon) {
        is ToastIcon.Vector -> rememberVectorPainter(icon.image)
        is ToastIcon.Resource -> painterResource(icon.id)
    }
    Image(
        painter = painter,
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        colorFilter = if (tint == Color.Unspecified) null else ColorFilter.tint(tint),
    )
}

// Glass

/**
 * A translucent pane tinted by the toast's status, with a glyph chip beside the text. The
 * default style.
 *
 * Its colours, type, metrics and elevation come from [ToastTheme]. Under increased contrast
 * its gradient edge turns solid. While lifted onto the action track it thins, so the track
 * shows through.
 */
public object GlassToastStyle : ToastStyle {
    override val drawsProgress: Boolean get() = true

    @Composable
    override fun Content(configuration: ToastStyleConfiguration) {
        GlassToastCard(configuration)
    }
}

@Composable
private fun GlassToastCard(configuration: ToastStyleConfiguration) {
    val theme = LocalToastTheme.current
    val palette = rememberToastPalette(theme)
    val metrics = configuration.metrics
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toastGlassSurface(configuration.status, configuration.isLifted, metrics.cornerRadius)
            .padding(metrics.contentPadding),
        verticalAlignment = if (configuration.progress == null) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(metrics.glyphSpacing),
    ) {
        ToastGlyph(configuration.status, configuration.icon, metrics.glyphSide, palette)
        // A card that finishes in place fades from one wording to the next.
        AnimatedContent(
            targetState = configuration,
            modifier = Modifier.weight(1f),
            contentKey = { phaseKey(it.toast.progressPhase) },
            transitionSpec = {
                (fadeIn(tween(250)) togetherWith fadeOut(tween(250))).using(SizeTransform(clip = false))
            },
            label = "toast-text",
        ) { current ->
            Column(verticalArrangement = Arrangement.spacedBy(metrics.textSpacing)) {
                val progress = current.progress
                if (progress != null) {
                    ProgressText(current, progress, metrics, palette)
                } else {
                    PlainText(current, metrics, palette)
                }
            }
        }
        configuration.progress?.let {
            it.CancelButton()
            it.RetryButton()
        }
    }
}

private fun phaseKey(phase: ToastProgressPhase?): String = when (phase) {
    null -> "none"
    is ToastProgressPhase.Running -> "running"
    else -> phase.toString()
}

@Composable
private fun PlainText(configuration: ToastStyleConfiguration, metrics: ToastMetrics, palette: ToastPalette) {
    ToastText(configuration.title, metrics.titleFont, palette.textPrimary, metrics.titleLineLimit)
    configuration.message?.let {
        ToastText(it, metrics.messageFont, palette.textSecondary, metrics.messageLineLimit)
    }
}

/**
 * The text of a card with work behind it: the title and percent on one row, the message,
 * the detail line and the bar. Line limits are fixed and digits are tabular, so a tick
 * never changes the card's height.
 */
@Composable
private fun ProgressText(
    configuration: ToastStyleConfiguration,
    progress: ToastProgressConfiguration,
    metrics: ToastMetrics,
    palette: ToastPalette,
) {
    val active = progress.phase.isActive
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        ToastText(
            configuration.title,
            metrics.titleFont,
            palette.textPrimary,
            if (active) metrics.progressTitleLineLimit else metrics.titleLineLimit,
            Modifier.weight(1f),
        )
        val percent = progress.percent
        if (active && percent != null) {
            ToastText(percent, metrics.messageFont.tabular(), palette.textSecondary, 1)
        }
    }
    configuration.message?.let {
        ToastText(it, metrics.messageFont, palette.textSecondary, metrics.messageLineLimit)
    }
    if (metrics.progressDetailLineLimit != 0 && active) {
        // The slot is always reserved while the work runs, so the first words of a detail
        // line do not push the bar down.
        val detail = progress.detail
        ToastText(
            detail ?: " ",
            metrics.messageFont.tabular(),
            if (detail == null) Color.Transparent else palette.textSecondary,
            metrics.progressDetailLineLimit,
        )
    }
    if (active) {
        Spacer(Modifier.height((metrics.progressSpacing - metrics.textSpacing).coerceAtLeast(0.dp)))
        progress.Bar()
    }
}

internal fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
internal fun ToastText(text: String, style: TextStyle, color: Color, lineLimit: Int?, modifier: Modifier = Modifier) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = lineLimit ?: Int.MAX_VALUE,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The status glyph on a tinted chip. Grows with the font scale, like the text beside it. */
@Composable
private fun ToastGlyph(status: ToastStatus, icon: ToastIcon, side: Dp, palette: ToastPalette) {
    val tint = palette.tint(status)
    val scaled = side * LocalDensity.current.fontScale
    Box(
        modifier = Modifier
            .size(scaled)
            .background(tint.copy(alpha = 0.18f), CircleShape)
            .border(0.8.dp, tint.copy(alpha = 0.30f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        ToastIconImage(icon, tint = tint, size = scaled * 0.52f)
    }
}

/**
 * The toast's pane, tinted by status: the theme's material, its neutral fill, then the
 * status wash, with a sheen, an edge and a coloured glow.
 *
 * The decorative layers give way under the settings that exist to suppress them: the
 * gradient edge loses to a solid border under increased contrast. The status wash survives
 * everything, because it is the only layer carrying meaning.
 */
@Composable
internal fun Modifier.toastGlassSurface(status: ToastStatus, lifted: Boolean, cornerRadius: Dp): Modifier {
    val theme = LocalToastTheme.current
    val palette = rememberToastPalette(theme)
    val accessibility = rememberToastAccessibility()
    val shape: Shape = RoundedCornerShape(cornerRadius)
    val base = when {
        accessibility.reduceTransparency -> palette.opaqueSurfaceFill
        lifted -> palette.liftedMaterial
        else -> palette.material
    }
    val fill = if (accessibility.reduceTransparency || lifted) Color.Transparent else palette.surfaceFill
    val wash = palette.surfaceWash(status)
    val showsSheen = !accessibility.reduceTransparency && !lifted
    val edge = if (accessibility.increaseContrast) {
        Modifier.border(1.dp, palette.contrastBorder(status), shape)
    } else {
        Modifier.border(
            0.9.dp,
            Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), palette.edgeTint(status))),
            shape,
        )
    }
    val shadowColor = if (lifted) Color.Black.copy(alpha = 0.1f) else theme.shadow.color
    val shadowRadius = if (lifted) 9.dp else theme.shadow.radius
    val shadowY = if (lifted) 6.dp else theme.shadow.y
    val glow = if (lifted) Color.Transparent else palette.glow(status)
    return this
        .dropShadow(shape, Shadow(radius = shadowRadius, color = shadowColor, offset = DpOffset(0.dp, shadowY)))
        .then(
            if (glow.alpha > 0f) {
                Modifier.dropShadow(shape, Shadow(radius = 18.dp, color = glow, offset = DpOffset(0.dp, 6.dp)))
            } else {
                Modifier
            },
        )
        .clip(shape)
        .background(base)
        .background(fill)
        .background(wash)
        .drawWithContent {
            drawContent()
            if (showsSheen) {
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.34f),
                        0.25f to Color.White.copy(alpha = 0.05f),
                        0.5f to Color.Transparent,
                    ),
                )
            }
        }
        .then(edge)
}

// Plain

/**
 * Icon, title and message, and nothing else: no surface and no fixed type.
 *
 * The unstyled baseline. Use it as the starting point for your own look, wrapping it in
 * whatever surface your design system uses:
 *
 * ```kotlin
 * object CardToastStyle : ToastStyle {
 *     override val drawsProgress get() = true
 *
 *     @Composable
 *     override fun Content(configuration: ToastStyleConfiguration) {
 *         Box(Modifier.shadow(8.dp, RoundedCornerShape(12.dp)).background(Color.White).padding(16.dp)) {
 *             PlainToastStyle.Content(configuration)
 *         }
 *     }
 * }
 * ```
 */
public object PlainToastStyle : ToastStyle {
    override val drawsProgress: Boolean get() = true

    @Composable
    override fun Content(configuration: ToastStyleConfiguration) {
        val palette = rememberToastPalette(LocalToastTheme.current)
        val text = ToastMetrics.body
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(configuration.metrics.progressSpacing),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToastIconImage(configuration.icon, tint = palette.textPrimary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ToastText(configuration.title, text, palette.textPrimary, null)
                    configuration.message?.let { ToastText(it, text, palette.textPrimary, null) }
                }
            }
            configuration.progress?.let { ToastProgressAccessory(it) }
        }
    }
}

/**
 * The bar and button added under a style that does not draw progress itself, so a custom
 * style written before progress toasts existed still shows them.
 */
@Composable
internal fun ToastProgressAccessory(configuration: ToastProgressConfiguration) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (configuration.phase.isActive) {
            configuration.Bar(Modifier.weight(1f))
        } else {
            Spacer(Modifier.weight(1f).width(0.dp))
        }
        configuration.CancelButton()
        configuration.RetryButton()
    }
}
