package io.github.davidricardowilde.toastkit.demo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.davidricardowilde.toastkit.ToastCenter
import io.github.davidricardowilde.toastkit.ToastDismissalScope
import io.github.davidricardowilde.toastkit.ToastDuration
import io.github.davidricardowilde.toastkit.ToastGroup
import io.github.davidricardowilde.toastkit.ToastMessage
import io.github.davidricardowilde.toastkit.ToastRemoval
import io.github.davidricardowilde.toastkit.ToastStatus

private val Uploads = ToastGroup("upload")

/** The `ToastDismissalScope` values, with names for a picker. */
private enum class ScopeChoice(val label: String, val scope: ToastDismissalScope) {
    OnScreen("On screen", ToastDismissalScope.OnScreen),
    Postponed("Postponed", ToastDismissalScope.Postponed),
    Everywhere("Everywhere", ToastDismissalScope.Everywhere),
}

/**
 * Removes toasts one at a time, by group, by test and all at once, with the removal style
 * and direction chosen below.
 */
@Composable
fun DismissalScreen(toasts: ToastCenter, settings: DemoSettings) {
    var burstCount by remember { mutableIntStateOf(0) }
    var lastId by remember { mutableStateOf<String?>(null) }
    var scope by remember { mutableStateOf(ScopeChoice.OnScreen) }
    var removedCount by remember { mutableStateOf<Int?>(null) }
    val direction = settings.direction.direction

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        FormSection(
            "Present",
            footer = "Persistent toasts never time out, so every removal below has something to remove.",
        ) {
            FormButton("Present a toast") {
                burstCount += 1
                val toast = ToastMessage(
                    title = "Toast #$burstCount",
                    message = "Dismiss it by id below.",
                    duration = ToastDuration.Indefinite,
                )
                lastId = toast.id
                toasts.present(toast)
            }
            FormButton("Uploads ×3") {
                for (number in 1..3) {
                    toasts.present(
                        ToastStatus.Normal,
                        title = "Uploading photo $number of 3",
                        message = "Dismiss them together below.",
                        duration = ToastDuration.Indefinite,
                        group = Uploads,
                    )
                }
            }
            FormButton("Persistent error") {
                toasts.present(
                    ToastStatus.Error,
                    title = "Sync failed",
                    message = "Stays until dismissed.",
                    duration = ToastDuration.Indefinite,
                )
            }
            FormButton("Postpone front toast", enabled = toasts.topmost != null) {
                toasts.topmost?.let { toasts.postpone(it.id) }
            }
            FormButton("Bring back postponed (${toasts.postponed.size})", enabled = toasts.postponed.isNotEmpty()) {
                toasts.restorePostponed()
            }
        }

        FormSection("Single") {
            FormButton("Dismiss the last one presented", enabled = lastId != null) {
                lastId?.let { toasts.dismiss(it) }
            }
            FormButton("Dismiss front toast") { toasts.dismissTopmost() }
        }

        FormSection("Group", footer = "Postponed members of the group go too.") {
            FormButton("Dismiss uploads (trail)") {
                removedCount = toasts.dismiss(group = Uploads, removal = ToastRemoval.trail(direction))
            }
        }

        FormSection("Where") {
            FormButton("Dismiss errors (slide)") {
                removedCount = toasts.dismiss(removal = ToastRemoval.slide(direction)) { it.status == ToastStatus.Error }
            }
        }

        FormSection(
            "All",
            footer = "Uses the removal style below. The postponed scope leaves the cards on screen alone.",
        ) {
            FormSegmented(ScopeChoice.entries, scope, { it.label }) { scope = it }
            FormButton("Dismiss all in scope", destructive = true) {
                removedCount = toasts.dismissAll(removal = settings.removal.removal(direction), scope = scope.scope)
            }
            removedCount?.let { FormText("Removed $it, postponed ones included.", secondary = true) }
        }

        FormSection(
            "Fade, slide or trail",
            footer = "The removal applies to toasts that expire and to Dismiss front toast. The group and error " +
                "buttons always use a trail or slide in the chosen direction. With animations turned off in " +
                "the system settings, every removal is a cross-fade.",
        ) {
            FormSegmented(RemovalChoice.entries, settings.removal, { it.label }) { settings.removal = it }
            FormChoiceList(DirectionChoice.entries, settings.direction, { it.label }) { settings.direction = it }
        }
    }
}
