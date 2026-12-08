package io.github.davidricardowilde.toastkit.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.davidricardowilde.toastkit.ToastCenter
import io.github.davidricardowilde.toastkit.ToastDuration
import io.github.davidricardowilde.toastkit.ToastEnvironment
import io.github.davidricardowilde.toastkit.ToastMetrics
import io.github.davidricardowilde.toastkit.ToastStatus
import io.github.davidricardowilde.toastkit.ToastWidth
import io.github.davidricardowilde.toastkit.Toasts

/** Font scales standing in for the iOS demo's Dynamic Type sizes. */
private enum class TypeSize(val label: String, val fontScale: Float) {
    Default("1×", 1f), Larger("1.3×", 1.3f), Huge("1.6×", 1.6f), Max("2×", 2f),
}

/**
 * Shows the three `ToastMetrics` presets side by side. Each pane owns its own `ToastCenter`,
 * because one center must never be drawn by two stacks.
 */
@Composable
fun SizesScreen(settings: DemoSettings) {
    val compact = remember { ToastCenter() }
    val regular = remember { ToastCenter() }
    val large = remember { ToastCenter() }
    var usesExplicitWidth by remember { mutableStateOf(false) }
    var typeSize by remember { mutableStateOf(TypeSize.Default) }
    val width: ToastWidth? = if (usesExplicitWidth) ToastWidth.Fraction(0.9f) else null

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                listOf("Compact" to compact, "Regular" to regular, "Large" to large).forEach { (name, center) ->
                    center.present(
                        ToastStatus.Normal,
                        title = "$name toast",
                        message = "Width, padding and type follow the preset.",
                        duration = ToastDuration.seconds(6),
                    )
                }
            }) { Text("Show in all") }
            OutlinedButton(onClick = { listOf(compact, regular, large).forEach { it.dismissAll() } }) {
                Text("Dismiss all")
            }
        }
        FormToggle("Explicit width 90 %", usesExplicitWidth) { usesExplicitWidth = it }
        FormSegmented(TypeSize.entries, typeSize, { it.label }) { typeSize = it }
        Text(
            "Each preset sizes its own pane. An explicit width passed to Toasts(width =) wins over the preset's " +
                "width. Raise the font scale to see the cap each preset applies.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, typeSize.fontScale)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SizePane("Compact", ToastMetrics.Compact, compact, width, settings, Modifier.weight(1f))
                SizePane("Regular", ToastMetrics.Regular, regular, width, settings, Modifier.weight(1f))
                SizePane("Large", ToastMetrics.Large, large, width, settings, Modifier.weight(1f))
            }
        }
    }
}

/** One preset's stage: a tinted box that hosts a single center's stack. */
@Composable
private fun SizePane(
    title: String,
    metrics: ToastMetrics,
    toasts: ToastCenter,
    width: ToastWidth?,
    settings: DemoSettings,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val shape = RoundedCornerShape(16.dp)
        ToastEnvironment(metrics = metrics) {
            Toasts(
                toasts,
                Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant, shape),
                placement = settings.placement,
                width = width,
                windowInsets = WindowInsets(0),
            ) {
                Box(Modifier.fillMaxSize())
            }
        }
    }
}
