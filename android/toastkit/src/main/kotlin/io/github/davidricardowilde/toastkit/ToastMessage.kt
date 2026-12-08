package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Immutable
import java.util.UUID

/**
 * Semantic role of a toast. The default style derives the card's whole colour scheme from
 * it (surface wash, edge, glyph and glow) plus the haptic played on arrival. Never spelled
 * out as a colour at the call site, so the same kind of notice looks the same everywhere.
 */
public enum class ToastStatus {
    /** Nothing is wrong and nothing is urgent. Neutral, no hue. */
    Normal,

    /** Something the user should look at but that has not failed. */
    Warning,

    /** Something failed. */
    Error,

    /** An announcement worth surfacing on its own. Carries the app's accent. */
    Notification,
}

/**
 * An image for a toast or one of its actions, named rather than drawn, so a toast can be
 * built and tested without a view host. The view layer turns it into a painter.
 *
 * ```kotlin
 * ToastIcon.Vector(Icons.Rounded.Delete)   // a Material icon or any ImageVector
 * ToastIcon.Resource(R.drawable.snooze)    // a drawable resource
 * ```
 */
@Immutable
public sealed interface ToastIcon {
    /** An [androidx.compose.ui.graphics.vector.ImageVector], such as a Material icon. */
    public data class Vector(val image: androidx.compose.ui.graphics.vector.ImageVector) : ToastIcon

    /** A drawable resource, by id. */
    public data class Resource(@androidx.annotation.DrawableRes val id: Int) : ToastIcon
}

/**
 * A caller-defined kind of toast, used to dismiss related toasts together.
 *
 * A group is just a name, `"sync"` or `"upload:$id"`. Presenting a toast never replaces
 * another in the same group; the group only matters when dismissing:
 *
 * ```kotlin
 * toasts.present(title = "Uploading…", group = ToastGroup("upload"))
 * toasts.dismiss(group = ToastGroup("upload"))
 * ```
 */
@JvmInline
public value class ToastGroup(public val rawValue: String) {
    override fun toString(): String = rawValue
}

/**
 * One notification in a [ToastCenter] stack.
 *
 * A toast is data: what it says, how long it stays, and what tapping or swiping it does.
 * How it looks belongs to the [ToastStyle] in effect.
 *
 * ```kotlin
 * ToastMessage(title = "Saved")
 *
 * ToastMessage(
 *     status = ToastStatus.Warning,
 *     title = "Low storage",
 *     message = "Free up space to keep syncing.",
 *     duration = ToastDuration.seconds(8),
 *     tapAction = ToastAction(title = "Manage storage") { router.open(Storage) },
 *     swipeActions = ToastSwipeActions(trailing = ToastAction.later(title = "Remind me")),
 * )
 * ```
 *
 * @property id Identity within the stack. Presenting an id already shown moves that toast
 *   to the front instead of adding a second card, so a repeated notice refreshes.
 * @property message Optional second line. The default style clamps it to two lines.
 * @property icon Replaces the status's own symbol. `null` uses the status symbol.
 * @property duration How long the toast stays up once it is topmost.
 * @property tapAction Runs when the card is tapped. `null` falls back to the stack's
 *   `onTap`, if any; with neither, taps pass through to the content behind.
 * @property swipeActions What swiping toward each side does.
 * @property group A caller-defined kind, so related toasts can be dismissed together.
 */
@Immutable
public class ToastMessage(
    public val id: String = UUID.randomUUID().toString(),
    public val status: ToastStatus = ToastStatus.Normal,
    public val title: String,
    public val message: String? = null,
    public val icon: ToastIcon? = null,
    public val duration: ToastDuration = ToastDuration.Automatic,
    public val tapAction: ToastAction? = null,
    public val swipeActions: ToastSwipeActions = ToastSwipeActions.standard,
    public val group: ToastGroup? = null,
) {
    /**
     * Where the work behind a progress toast is, or `null` for an ordinary toast. Set by
     * the center for toasts made with [ToastCenter.track] and [ToastCenter.withProgress].
     *
     * The `Running` payload is a snapshot that ticks do not rewrite; see
     * [ToastProgressPhase]. Useful in `dismiss { }`:
     *
     * ```kotlin
     * toasts.dismiss { it.progressPhase == null }   // everything but progress
     * ```
     */
    public var progressPhase: ToastProgressPhase? = null
        private set

    /** A copy with the given changes. The progress phase is carried over. */
    public fun copy(
        id: String = this.id,
        status: ToastStatus = this.status,
        title: String = this.title,
        message: String? = this.message,
        icon: ToastIcon? = this.icon,
        duration: ToastDuration = this.duration,
        tapAction: ToastAction? = this.tapAction,
        swipeActions: ToastSwipeActions = this.swipeActions,
        group: ToastGroup? = this.group,
    ): ToastMessage = ToastMessage(id, status, title, message, icon, duration, tapAction, swipeActions, group)
        .also { it.progressPhase = progressPhase }

    /** A copy carrying [phase]. */
    internal fun withPhase(phase: ToastProgressPhase?): ToastMessage =
        copy().also { it.progressPhase = phase }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ToastMessage) return false
        return id == other.id && status == other.status && title == other.title &&
            message == other.message && icon == other.icon && duration == other.duration &&
            tapAction == other.tapAction && swipeActions == other.swipeActions &&
            group == other.group && progressPhase == other.progressPhase
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + status.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + (message?.hashCode() ?: 0)
        result = 31 * result + (progressPhase?.hashCode() ?: 0)
        return result
    }

    override fun toString(): String = "ToastMessage(id=$id, status=$status, title=$title, phase=$progressPhase)"
}
