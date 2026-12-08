package io.github.davidricardowilde.toastkit.demo

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import io.github.davidricardowilde.toastkit.ToastCenter
import io.github.davidricardowilde.toastkit.ToastEnvironment
import io.github.davidricardowilde.toastkit.ToastSwipeHints
import io.github.davidricardowilde.toastkit.ToastTheme
import io.github.davidricardowilde.toastkit.Toasts

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { DemoApp() }
    }
}

enum class DemoTab(val title: String, val icon: ImageVector) {
    Playground("Playground", Icons.AutoMirrored.Filled.List),
    Styles("Styles", Icons.Filled.Create),
    Sizes("Sizes", Icons.Filled.Settings),
    Dismissal("Dismissal", Icons.Filled.Delete),
    Progress("Progress", Icons.Filled.Refresh),
}

/** The demo's root: five screens behind a navigation bar, all sharing one toast center. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DemoApp() {
    val toasts = remember { ToastCenter() }
    val settings = remember { DemoSettings() }
    // Outlives the tabs, so work started on one keeps running while another is open.
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(DemoTab.Playground) }

    DemoTheme {
        Scaffold(
            topBar = { TopAppBar(title = { Text(tab.title) }) },
            bottomBar = {
                NavigationBar {
                    DemoTab.entries.forEach { entry ->
                        NavigationBarItem(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            icon = { Icon(entry.icon, contentDescription = null) },
                            label = { Text(entry.title) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding),
            ) {
                DemoToasts(toasts, settings) {
                    when (tab) {
                        DemoTab.Playground -> PlaygroundScreen(toasts, settings)
                        DemoTab.Styles -> StylesScreen(toasts, settings)
                        // The panes own their centers, so this page's stack stays empty.
                        DemoTab.Sizes -> SizesScreen(settings)
                        DemoTab.Dismissal -> DismissalScreen(toasts, settings)
                        DemoTab.Progress -> ProgressScreen(toasts, scope)
                    }
                }
            }
        }
    }
}

/**
 * Hosts the shared toast center around a page, with the demo's style, theme, size and
 * action log. Each tab hosts its own stack, so postponed toasts come back on a tab switch,
 * as on iOS.
 */
@Composable
private fun DemoToasts(toasts: ToastCenter, settings: DemoSettings, content: @Composable () -> Unit) {
    ToastEnvironment(
        style = settings.style.toastStyle(),
        theme = if (settings.theme == ThemeChoice.Brand) BrandToastTheme else ToastTheme.Standard,
        metrics = settings.size.metrics,
        swipeHints = if (settings.immediateSwipeHints) ToastSwipeHints.Immediate else ToastSwipeHints.AfterHold,
        removal = settings.removal.removal(settings.direction.direction),
        onToastAction = { toast, action -> settings.recentActions.add("${action.title} — ${toast.title}") },
    ) {
        Toasts(toasts, Modifier.fillMaxSize(), placement = settings.placement) {
            content()
        }
    }
}

@Composable
private fun DemoTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}
