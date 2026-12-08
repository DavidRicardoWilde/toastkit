package io.github.davidricardowilde.toastkit.demo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.List
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.davidricardowilde.toastkit.ToastAction
import io.github.davidricardowilde.toastkit.ToastCenter
import io.github.davidricardowilde.toastkit.ToastGroup
import io.github.davidricardowilde.toastkit.ToastIcon
import io.github.davidricardowilde.toastkit.ToastProgress
import io.github.davidricardowilde.toastkit.ToastProgressOptions
import io.github.davidricardowilde.toastkit.ToastProgressResult
import io.github.davidricardowilde.toastkit.ToastSwipeActions
import io.github.davidricardowilde.toastkit.cancelProgress
import io.github.davidricardowilde.toastkit.track
import io.github.davidricardowilde.toastkit.withProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val ProgressGroup = ToastGroup("progress")
private val BurstGroup = ToastGroup("burst")

/** Why the demo's first sync attempt fails. */
private class DemoSyncException : Exception("offline")

/**
 * Persistent progress toasts: work that runs while the card stays up, then turns into its
 * result in place.
 *
 * @param scope Outlives the tab, so switching tabs never cancels the work.
 */
@Composable
fun ProgressScreen(toasts: ToastCenter, scope: CoroutineScope) {
    var cancelsBySwipe by remember { mutableStateOf(false) }
    var confirmsCancel by remember { mutableStateOf(false) }
    val options = ToastProgressOptions(
        confirmsCancel = confirmsCancel,
        swipeActions = if (cancelsBySwipe) {
            ToastSwipeActions(leading = ToastAction.cancelProgress, trailing = ToastAction.hideProgress)
        } else {
            ToastSwipeActions.progress
        },
    )
    val demos = ProgressDemos(toasts, scope, options)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        FormSection(
            "Run",
            footer = "The photo upload reports bytes from withProgress. The video upload is a Job handed to the " +
                "handle with cancels(job), so Cancel stops it. The sync fails on its first attempt; Retry starts " +
                "a new run on the same card.",
        ) {
            FormButton("Photo upload") { demos.uploadPhoto() }
            FormButton("Video upload (Cancel cancels the Job)") { demos.uploadVideo() }
            FormButton("Sync that fails, then Retry") { demos.sync(UUID.randomUUID().toString(), attempt = 1) }
        }

        FormSection(
            "Stack",
            footer = "The stack holds five, so the burst hides its oldest running card instead of losing it. " +
                "Hiding never cancels. Swipe the second button's card away, and the failure brings it back.",
        ) {
            FormButton("Burst of 6") { demos.burst() }
            FormButton("Swipe to hide, then fail") { demos.hideThenFail() }
            FormButton("Cancel the burst") { toasts.cancelProgress(BurstGroup) }
        }

        FormSection(
            "Options",
            footer = "A swipe only hides a running card unless Swipe left cancels is on. Confirm Cancel asks for a " +
                "second tap on Cancel. Both apply to the next progress toast.",
        ) {
            FormToggle("Swipe left cancels", cancelsBySwipe) { cancelsBySwipe = it }
            FormToggle("Confirm Cancel", confirmsCancel) { confirmsCancel = it }
        }

        FormSection(footer = "Dismissing running cards hides them; the work goes on.") {
            FormButton("Dismiss all", destructive = true) { toasts.dismissAll() }
        }
    }
}

private class ProgressDemos(
    private val toasts: ToastCenter,
    private val scope: CoroutineScope,
    private val options: ToastProgressOptions,
) {
    fun uploadPhoto() {
        val total = 24_000_000L
        scope.launch {
            runCatching {
                toasts.withProgress(
                    title = "Uploading photo",
                    message = "IMG_2041.heic",
                    icon = ToastIcon.Vector(Icons.Filled.Face),
                    group = ProgressGroup,
                    success = { _: Unit -> ToastProgressResult(title = "Photo uploaded", message = "IMG_2041.heic") },
                    options = options,
                ) { report ->
                    var sent = 0L
                    while (sent < total) {
                        delay(120.milliseconds)
                        sent = minOf(total, sent + 900_000)
                        report(ToastProgress.bytes(sent, of = total))
                    }
                }
            }
            // The card already shows the outcome.
        }
    }

    fun uploadVideo() {
        val total = 120_000_000L
        val handle = toasts.track(
            title = "Uploading video",
            message = "Holiday.mov",
            icon = ToastIcon.Vector(Icons.Filled.PlayArrow),
            progress = ToastProgress.bytes(0, of = total),
            group = ProgressGroup,
            options = options,
        )
        val job = scope.launch {
            var sent = 0L
            while (sent < total) {
                delay(150.milliseconds)
                sent = minOf(total, sent + 2_000_000)
                handle.update(ToastProgress.bytes(sent, of = total))
            }
            handle.succeed(ToastProgressResult(title = "Video uploaded", message = "Holiday.mov"))
        }
        // Cancel now cancels this job, which finishes the card.
        handle.cancels(job)
    }

    fun sync(id: String, attempt: Int) {
        scope.launch {
            runCatching {
                toasts.withProgress(
                    id = id,
                    title = if (attempt == 1) "Syncing library" else "Syncing library, attempt $attempt",
                    icon = ToastIcon.Vector(Icons.Filled.Refresh),
                    group = ProgressGroup,
                    success = { _: Unit -> ToastProgressResult(title = "Library synced") },
                    failure = { ToastProgressResult(title = "Sync failed", message = "The server went away. Try again.") },
                    onRetry = { sync(id, attempt + 1) },
                    options = options,
                ) { report ->
                    for (step in 1..10) {
                        delay(250.milliseconds)
                        report(ToastProgress.items(step.toLong(), of = 10))
                        if (attempt == 1 && step == 6) throw DemoSyncException()
                    }
                }
            }
        }
    }

    fun burst() {
        for (number in 1..6) {
            scope.launch {
                runCatching {
                    toasts.withProgress(
                        title = "Copying file $number of 6",
                        icon = ToastIcon.Vector(Icons.Filled.List),
                        group = BurstGroup,
                        options = options,
                    ) { report ->
                        val steps = 20 + number * 6
                        for (step in 1..steps) {
                            delay(200.milliseconds)
                            report(step.toDouble() / steps)
                        }
                    }
                }
            }
        }
    }

    fun hideThenFail() {
        val handle = toasts.track(
            title = "Exporting report",
            message = "Swipe this away. It fails in a few seconds.",
            icon = ToastIcon.Vector(Icons.Filled.Share),
            progress = ToastProgress.fraction(0.4),
            group = ProgressGroup,
            options = options,
        )
        scope.launch {
            delay(6.seconds)
            handle.fail(ToastProgressResult(title = "Export failed", message = "The disk is full."))
        }
    }
}
