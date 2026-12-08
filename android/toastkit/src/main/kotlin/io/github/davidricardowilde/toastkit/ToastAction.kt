package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Immutable

/**
 * Something the user can do with a toast: tap it, swipe it, or carry it along the
 * long-press track into an end.
 *
 * An action says what it *is* (its words, icon and role) and what happens to the toast
 * afterwards ([Effect]). Its [handler] does the work. Every action also reaches any
 * `onToastAction` observer above the stack, so an app can handle actions in one place by
 * [id] instead of, or as well as, in lambdas.
 *
 * ```kotlin
 * ToastAction(
 *     id = "archive",
 *     title = "Archive",
 *     subtitle = "Keeps a copy",
 *     icon = ToastIcon.Vector(Icons.Rounded.Archive),
 *     confirmation = "Archived",
 * ) { toast -> store.archive(toast.id) }
 * ```
 *
 * @property id Stable identity for handling the action by name. Defaults to the title.
 * @property title The action's name, shown on the long-press track and read by TalkBack.
 * @property subtitle A second, smaller line under the title on the track.
 * @property icon Drawn before the title on the track.
 * @property confirmation Shown in place of the title once the action is chosen on the track.
 * @property handler Runs when the action is chosen, before the toast is dismissed or
 *   postponed. It receives the toast the action was chosen on.
 */
@Immutable
public class ToastAction(
    id: String? = null,
    public val title: String,
    public val subtitle: String? = null,
    public val icon: ToastIcon? = null,
    public val confirmation: String? = null,
    public val role: Role = Role.Standard,
    public val effect: Effect = Effect.Dismiss,
    public val handler: ((ToastMessage) -> Unit)? = null,
) {
    public val id: String = id ?: title

    /** What kind of action this is. Drives the colour of its end of the track and its haptic. */
    public enum class Role {
        /** Removes something. Red by default. */
        Destructive,

        /** An ordinary follow-up, such as coming back later. Indigo by default. */
        Standard,

        /** A quiet way out, such as hiding the toast. Graphite by default. */
        Subdued,
    }

    /** What happens to the toast once the action has run. */
    public enum class Effect {
        /** The toast is removed for good. The default. */
        Dismiss,

        /**
         * The toast is set aside and comes back the next time its stack appears: in
         * practice, the next time the user opens the screen it lives on. See
         * [ToastCenter.postpone].
         */
        Postpone,
    }

    /**
     * Compares what an action shows and what it does to the toast. Handlers are lambdas,
     * which cannot be compared, so two actions differing only in their handler are equal.
     */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ToastAction) return false
        return id == other.id && title == other.title && subtitle == other.subtitle &&
            icon == other.icon && confirmation == other.confirmation &&
            role == other.role && effect == other.effect
    }

    override fun hashCode(): Int = 31 * id.hashCode() + title.hashCode()

    override fun toString(): String = "ToastAction(id=$id, title=$title, role=$role, effect=$effect)"

    public companion object {
        /** [id] of the built-in [delete] action. */
        public const val DELETE_ID: String = "toastkit.delete"

        /** [id] of the built-in [later] action. */
        public const val LATER_ID: String = "toastkit.later"

        /** [id] of the action a stack-level `onTap` runs as. */
        public const val TAP_ID: String = "toastkit.tap"

        /** [id] of the built-in [hideProgress] action. */
        public const val HIDE_PROGRESS_ID: String = "toastkit.progress.hide"

        /** [id] of the built-in [cancelProgress] action. */
        public const val CANCEL_PROGRESS_ID: String = "toastkit.progress.cancel"

        /**
         * Removes the toast. The default leading swipe, to the left in a left-to-right
         * layout. Anything left `null` keeps the built-in value.
         */
        public fun delete(
            title: String? = null,
            subtitle: String? = null,
            icon: ToastIcon? = null,
            confirmation: String? = null,
            handler: ((ToastMessage) -> Unit)? = null,
        ): ToastAction = ToastAction(
            id = DELETE_ID,
            title = title ?: ToastStrings.delete,
            subtitle = subtitle,
            icon = icon ?: ToastIcon.Vector(ToastSymbols.Delete),
            confirmation = confirmation ?: ToastStrings.deleteDone,
            role = Role.Destructive,
            effect = Effect.Dismiss,
            handler = handler,
        )

        /**
         * Sets the toast aside until its screen is next opened. The default trailing swipe,
         * to the right in a left-to-right layout. Anything left `null` keeps the built-in
         * value.
         */
        public fun later(
            title: String? = null,
            subtitle: String? = null,
            icon: ToastIcon? = null,
            confirmation: String? = null,
            handler: ((ToastMessage) -> Unit)? = null,
        ): ToastAction = ToastAction(
            id = LATER_ID,
            title = title ?: ToastStrings.later,
            subtitle = subtitle ?: ToastStrings.laterSubtitle,
            icon = icon ?: ToastIcon.Vector(ToastSymbols.Later),
            confirmation = confirmation ?: ToastStrings.laterDone,
            role = Role.Standard,
            effect = Effect.Postpone,
            handler = handler,
        )

        /**
         * Hides a running progress toast. The work carries on, and a failure brings the
         * card back. What swiping a progress toast does unless told otherwise.
         */
        public val hideProgress: ToastAction
            get() = ToastAction(
                id = HIDE_PROGRESS_ID,
                title = ToastStrings.hide,
                icon = ToastIcon.Vector(ToastSymbols.Hide),
                role = Role.Subdued,
                effect = Effect.Dismiss,
            )

        /**
         * Hides a running progress toast *and* cancels its work. Opt in with
         * `ToastSwipeActions(leading = ToastAction.cancelProgress, trailing = ToastAction.hideProgress)`;
         * swiping never cancels otherwise.
         */
        public val cancelProgress: ToastAction
            get() = ToastAction(
                id = CANCEL_PROGRESS_ID,
                title = ToastStrings.cancel,
                icon = ToastIcon.Vector(ToastSymbols.Cancel),
                role = Role.Destructive,
                effect = Effect.Dismiss,
            )
    }
}

/**
 * What swiping a toast does: one action for each direction.
 *
 * A quick swipe runs an action at once. Pressing and holding first lifts the card onto a
 * track with each action drawn at its end, so the user can see what each way does before
 * letting go. With [ToastSwipeHints.Immediate] set, the swipe itself lifts the card.
 *
 * ```kotlin
 * ToastSwipeActions()                                              // delete ← → later
 * ToastSwipeActions(trailing = ToastAction.later(title = "Snooze"))
 * ToastSwipeActions(leading = ToastAction.delete(), trailing = null)   // one way only
 * ToastSwipeActions.vertical(up = ToastAction.later(), down = ToastAction.delete())
 * ToastSwipeActions.disabled                                       // no swiping
 * ```
 */
@Immutable
public data class ToastSwipeActions(
    /** Run by swiping toward the leading side. [ToastAction.delete] by default. */
    val leading: ToastAction? = ToastAction.delete(),
    /** Run by swiping toward the trailing side. [ToastAction.later] by default. */
    val trailing: ToastAction? = ToastAction.later(),
    /** Run by swiping up. Nothing by default. */
    val up: ToastAction? = null,
    /** Run by swiping down. Nothing by default. */
    val down: ToastAction? = null,
) {
    /** True when there is nothing to swipe into. */
    val isEmpty: Boolean get() = leading == null && trailing == null && up == null && down == null

    internal fun action(side: ToastTrackSide): ToastAction? = when (side) {
        ToastTrackSide.Leading -> leading
        ToastTrackSide.Trailing -> trailing
        ToastTrackSide.Up -> up
        ToastTrackSide.Down -> down
    }

    /** Whether either end of [axis] has an action. */
    internal fun hasActions(axis: ToastSwipeAxis): Boolean =
        action(axis.negative) != null || action(axis.positive) != null

    public companion object {
        /** Up and down only: a sideways swipe does nothing. */
        public fun vertical(up: ToastAction?, down: ToastAction?): ToastSwipeActions =
            ToastSwipeActions(leading = null, trailing = null, up = up, down = down)

        /** Left and right only. The same as the default, spelled out. */
        public fun horizontal(
            leading: ToastAction? = ToastAction.delete(),
            trailing: ToastAction? = ToastAction.later(),
        ): ToastSwipeActions = ToastSwipeActions(leading = leading, trailing = trailing)

        /** Delete one way, later the other. What every toast offers unless told otherwise. */
        public val standard: ToastSwipeActions get() = ToastSwipeActions()

        /**
         * No way does anything, and a long press is inert. The toast leaves when its
         * countdown ends, when it is tapped, or from code.
         */
        public val disabled: ToastSwipeActions get() = ToastSwipeActions(leading = null, trailing = null)

        /**
         * Hide the card either way. What a running progress toast offers by default: the
         * work goes on, and nothing is cancelled by accident.
         */
        public val progress: ToastSwipeActions
            get() = ToastSwipeActions(leading = ToastAction.hideProgress, trailing = ToastAction.hideProgress)
    }
}
