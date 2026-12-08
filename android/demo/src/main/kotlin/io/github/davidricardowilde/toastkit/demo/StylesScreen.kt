package io.github.davidricardowilde.toastkit.demo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.davidricardowilde.toastkit.ToastCenter
import io.github.davidricardowilde.toastkit.ToastStatus
import io.github.davidricardowilde.toastkit.ToastSymbols

/**
 * Switches between the glass default, plain and a custom `ToastStyle`, and between the
 * standard theme and one built with `ToastTheme.statusTint`, and picks a size.
 */
@Composable
fun StylesScreen(toasts: ToastCenter, settings: DemoSettings) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        FormSection(
            "Style",
            footer = "Glass is the default. Plain draws no surface. Custom is BannerToastStyle in DemoStyles.kt.",
        ) {
            FormSegmented(StyleChoice.entries, settings.style, { it.label }) { settings.style = it }
        }

        FormSection(
            "Theme",
            footer = "Brand maps an app palette with ToastTheme.statusTint and changes the title font and corner " +
                "radius. The glass style reads the theme; the custom style ignores it.",
        ) {
            FormSegmented(ThemeChoice.entries, settings.theme, { it.label }) { settings.theme = it }
        }

        FormSection(
            "Size",
            footer = "ToastMetrics sets width, padding, type, glyph and the press-and-hold track. A theme's own " +
                "font, radius or padding still wins. Hold a toast to see the track scale.",
        ) {
            FormSegmented(SizeChoice.entries, settings.size, { it.label }) { settings.size = it }
        }

        FormSection("Preview") {
            ToastStatus.entries.forEach { status ->
                FormButton(status.displayName, ToastSymbols.forStatus(status)) {
                    toasts.present(
                        status,
                        title = status.displayName,
                        message = "${settings.style.label} style, ${settings.theme.label} theme",
                    )
                }
            }
            FormButton("One of each") {
                ToastStatus.entries.forEach { status ->
                    toasts.present(status, title = status.displayName, message = "${settings.style.label} style")
                }
            }
        }
    }
}
