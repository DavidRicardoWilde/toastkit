package io.github.davidricardowilde.toastkit.demo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.davidricardowilde.toastkit.ToastAction
import io.github.davidricardowilde.toastkit.ToastCenter
import io.github.davidricardowilde.toastkit.ToastDuration
import io.github.davidricardowilde.toastkit.ToastIcon
import io.github.davidricardowilde.toastkit.ToastMessage
import io.github.davidricardowilde.toastkit.ToastPlacement
import io.github.davidricardowilde.toastkit.ToastStatus
import io.github.davidricardowilde.toastkit.ToastSwipeActions
import io.github.davidricardowilde.toastkit.ToastSymbols

/**
 * Presents toasts that exercise each behaviour: the stack, tapping, swiping in any
 * direction, pressing and holding, and placement. Dismissal and progress have their own tabs.
 */
@Composable
fun PlaygroundScreen(toasts: ToastCenter, settings: DemoSettings) {
    var burstCount by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        FormSection("Present") {
            ToastStatus.entries.forEach { status ->
                FormButton(status.displayName, ToastSymbols.forStatus(status)) {
                    toasts.present(status, title = status.displayName, message = "A ${status.displayName} toast.")
                }
            }
        }

        FormSection(
            "Stacking",
            footer = "Up to three cards show; older ones peek out behind the newest. Swiping right sets a toast " +
                "aside for later; postponed toasts come back when you switch tabs, or right away with the button " +
                "above. The Dismissal tab has the single, group, error and trail removals.",
        ) {
            FormButton("Burst of 4") {
                ToastStatus.entries.forEach { status ->
                    burstCount += 1
                    toasts.present(status, title = "Toast #$burstCount", message = "Only the front card counts down.")
                }
            }
            FormButton("Persistent toast") {
                toasts.present(
                    ToastStatus.Error,
                    title = "Sync failed",
                    message = "Stays until you swipe it away.",
                    duration = ToastDuration.Indefinite,
                )
            }
            FormButton("Dismiss all", destructive = true) { toasts.dismissAll() }
            FormButton("Bring back postponed (${toasts.postponed.size})", enabled = toasts.postponed.isNotEmpty()) {
                toasts.restorePostponed()
            }
        }

        FormSection("Tap") {
            FormButton("Toast with a tap action") {
                toasts.present(
                    ToastStatus.Normal,
                    title = "Moved to Trash",
                    message = "Tap to undo",
                    icon = ToastIcon.Vector(Icons.Filled.Delete),
                    tapAction = ToastAction(id = "undo", title = "Undo") { toast ->
                        settings.recentActions.add("Undo handler ran for “${toast.title}”")
                    },
                )
            }
        }

        FormSection(
            "Swipe, press and hold",
            footer = "Press and hold a card to lift it onto a track with its actions, then carry it to one end. " +
                "With immediate swipe hints the track appears as soon as a swipe starts.",
        ) {
            FormButton("Custom swipe actions") {
                toasts.present(
                    ToastMessage(
                        status = ToastStatus.Notification,
                        title = "New message",
                        message = "Swipe left or right, or press and hold to see both actions.",
                        icon = ToastIcon.Vector(Icons.Filled.Email),
                        duration = ToastDuration.seconds(8),
                        swipeActions = ToastSwipeActions(
                            leading = ToastAction.delete(title = "Delete", subtitle = "Gone for good"),
                            trailing = ToastAction(
                                id = "archive",
                                title = "Archive",
                                subtitle = "Keeps a copy",
                                icon = ToastIcon.Vector(Icons.Filled.Star),
                                confirmation = "Archived",
                                role = ToastAction.Role.Subdued,
                                effect = ToastAction.Effect.Dismiss,
                            ),
                        ),
                    ),
                )
            }
            FormButton("Snooze to the right") {
                toasts.present(
                    ToastStatus.Warning,
                    title = "Battery low",
                    message = "Swipe right to snooze it until later.",
                    swipeActions = ToastSwipeActions(trailing = ToastAction.later(title = "Snooze")),
                )
            }
            FormButton("Swipe up or down") {
                toasts.present(
                    ToastMessage(
                        status = ToastStatus.Notification,
                        title = "Meeting in 5 minutes",
                        message = "Swipe up to snooze, down to dismiss.",
                        icon = ToastIcon.Vector(Icons.Filled.DateRange),
                        duration = ToastDuration.seconds(8),
                        swipeActions = ToastSwipeActions.vertical(
                            up = ToastAction.later(title = "Snooze"),
                            down = ToastAction.delete(title = "Dismiss"),
                        ),
                    ),
                )
            }
            FormButton("Swipe all four ways") {
                toasts.present(
                    ToastMessage(
                        status = ToastStatus.Normal,
                        title = "Photo saved",
                        message = "Swipe any way, or press and hold.",
                        icon = ToastIcon.Vector(Icons.Filled.ThumbUp),
                        duration = ToastDuration.seconds(8),
                        swipeActions = ToastSwipeActions(
                            leading = ToastAction.delete(title = "Delete"),
                            trailing = ToastAction.later(title = "Later"),
                            up = ToastAction(
                                id = "favorite",
                                title = "Favorite",
                                icon = ToastIcon.Vector(Icons.Filled.Favorite),
                                confirmation = "Favorited",
                                role = ToastAction.Role.Subdued,
                            ),
                            down = ToastAction(
                                id = "share",
                                title = "Share",
                                icon = ToastIcon.Vector(Icons.Filled.Share),
                                role = ToastAction.Role.Subdued,
                            ),
                        ),
                    ),
                )
            }
            FormButton("No swiping") {
                toasts.present(
                    ToastStatus.Normal,
                    title = "Swipe disabled",
                    message = "This one only times out.",
                    swipeActions = ToastSwipeActions.disabled,
                )
            }
        }

        FormSection("Swipe hints") {
            FormToggle("Show the track as a swipe starts", settings.immediateSwipeHints) {
                settings.immediateSwipeHints = it
            }
        }

        FormSection("Placement") {
            FormSegmented(
                listOf(ToastPlacement.Top, ToastPlacement.Bottom),
                settings.placement,
                label = { if (it == ToastPlacement.Top) "Top" else "Bottom" },
            ) { settings.placement = it }
        }

        FormSection("Recent actions") {
            if (settings.recentActions.isEmpty()) {
                FormText("Tap or swipe a toast.", secondary = true)
            } else {
                settings.recentActions.asReversed().forEach { FormText(it) }
                FormButton("Clear", destructive = true) { settings.recentActions.clear() }
            }
        }
    }
}
