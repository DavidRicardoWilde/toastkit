package io.github.davidricardowilde.toastkit

/** Which toasts a batch dismissal reaches. */
public enum class ToastDismissalScope {
    /** Only the toasts in the stack: the ones showing or waiting behind the visible cards. */
    OnScreen,

    /** Only the toasts set aside by a postpone action. See [ToastCenter.postponed]. */
    Postponed,

    /** Both. */
    Everywhere;

    internal val includesOnScreen: Boolean get() = this != Postponed
    internal val includesPostponed: Boolean get() = this != OnScreen
}
