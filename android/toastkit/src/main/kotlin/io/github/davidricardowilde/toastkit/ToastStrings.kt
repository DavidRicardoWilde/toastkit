package io.github.davidricardowilde.toastkit

import android.content.Context
import android.text.format.Formatter
import androidx.startup.Initializer
import java.text.NumberFormat
import java.util.Locale

/**
 * The kit's own words, looked up in the application's resources.
 *
 * The model is built without a view host, so it cannot ask a composable for a context.
 * [ToastKitInitializer] hands the application context over at start-up and every stack
 * refreshes it; until then (in a unit test, say) the English text is used.
 */
internal object ToastStrings {
    @Volatile
    var context: Context? = null

    private fun string(id: Int, fallback: String, vararg args: Any): String {
        val resources = context?.resources ?: return if (args.isEmpty()) fallback else fallback.format(*args)
        return resources.getString(id, *args)
    }

    val delete: String get() = string(R.string.toast_action_delete, "Delete")
    val deleteDone: String get() = string(R.string.toast_action_delete_done, "Deleted")
    val later: String get() = string(R.string.toast_action_later, "Later")
    val laterSubtitle: String get() = string(R.string.toast_action_later_subtitle, "Next visit")
    val laterDone: String get() = string(R.string.toast_action_later_done, "See you later")
    val hide: String get() = string(R.string.toast_action_hide, "Hide")
    val cancel: String get() = string(R.string.toast_action_cancel, "Cancel")
    val open: String get() = string(R.string.toast_action_open, "Open")
    val dismiss: String get() = string(R.string.toast_a11y_dismiss, "Dismiss notification")

    val progressDone: String get() = string(R.string.toast_progress_done, "Done")
    val progressFailed: String get() = string(R.string.toast_progress_failed, "Couldn't finish")
    val progressCancelled: String get() = string(R.string.toast_progress_cancelled, "Cancelled")
    val progressCancelling: String get() = string(R.string.toast_progress_cancelling, "Cancelling…")
    val progressInProgress: String get() = string(R.string.toast_progress_inProgress, "In progress")
    val progressRetry: String get() = string(R.string.toast_progress_retry, "Retry")
    val progressConfirmCancel: String get() = string(R.string.toast_progress_confirmCancel, "Tap again to cancel")

    fun progressBytes(done: String, whole: String): String =
        string(R.string.toast_progress_bytes, "%1\$s of %2\$s", done, whole)

    fun progressItems(done: Long, whole: Long): String =
        string(R.string.toast_progress_items, "%1\$s of %2\$s", formatNumber(done), formatNumber(whole))

    /** "3 notifications dismissed". */
    fun batchDismissed(count: Int): String {
        val resources = context?.resources
            ?: return if (count == 1) "1 notification dismissed" else "$count notifications dismissed"
        return resources.getQuantityString(R.plurals.toast_a11y_dismissed, count, count)
    }

    fun progressStarted(title: String): String = string(R.string.toast_a11y_progress_started, "%1\$s started", title)
    fun progressSucceeded(title: String): String = string(R.string.toast_a11y_progress_succeeded, "%1\$s done", title)
    fun progressFailedSpoken(title: String): String = string(R.string.toast_a11y_progress_failed, "%1\$s failed", title)
    fun progressCancelledSpoken(title: String): String =
        string(R.string.toast_a11y_progress_cancelled, "%1\$s cancelled", title)

    fun progressMilestone(title: String, percent: Int): String =
        string(R.string.toast_a11y_progress_milestone, "%1\$s, %2\$d percent", title, percent)

    /** The accessibility hint naming the ways a toast swipes. */
    fun hint(horizontal: Boolean, vertical: Boolean, tappable: Boolean): String {
        val (id, fallback) = when {
            horizontal && vertical -> if (tappable) {
                R.string.toast_a11y_hint_any_activate to
                    "Tap to open. Swipe in any direction, or touch and hold, to choose an action"
            } else {
                R.string.toast_a11y_hint_any to "Swipe in any direction, or touch and hold, to choose an action"
            }
            vertical -> if (tappable) {
                R.string.toast_a11y_hint_vertical_activate to
                    "Tap to open. Swipe up or down, or touch and hold, to choose an action"
            } else {
                R.string.toast_a11y_hint_vertical to "Swipe up or down, or touch and hold, to choose an action"
            }
            else -> if (tappable) {
                R.string.toast_a11y_hint_activate to
                    "Tap to open. Swipe left or right, or touch and hold, to choose an action"
            } else {
                R.string.toast_a11y_hint to "Swipe left or right, or touch and hold, to choose an action"
            }
        }
        return string(id, fallback)
    }

    /** A byte count, written the way the system writes file sizes. */
    fun formatBytes(bytes: Long): String {
        val context = context ?: return fallbackBytes(bytes)
        return Formatter.formatShortFileSize(context, bytes)
    }

    fun formatNumber(value: Long): String = NumberFormat.getIntegerInstance(locale).format(value)

    /** "42%". */
    fun formatPercent(fraction: Double): String =
        NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 0 }.format(fraction)

    private val locale: Locale
        get() = context?.resources?.configuration?.locales?.get(0) ?: Locale.getDefault()

    private fun fallbackBytes(bytes: Long): String {
        val units = listOf("bytes", "kB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1000 && unit < units.lastIndex) {
            value /= 1000
            unit += 1
        }
        return if (unit == 0) "$bytes bytes" else String.format(Locale.US, "%.1f %s", value, units[unit])
            .replace(".0 ", " ")
    }
}

/**
 * Hands the application context to the kit at start-up, through AndroidX App Startup, so
 * the built-in actions' titles and the spoken announcements are localized from the first
 * toast. Nothing to call: the library's manifest registers it.
 */
public class ToastKitInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        ToastStrings.context = context.applicationContext
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
