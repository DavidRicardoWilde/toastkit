package io.github.davidricardowilde.toastkit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The glyphs the kit draws itself: status symbols and the built-in actions' icons.
 *
 * Material Design shapes, drawn from path data so the library does not pull in the icon
 * packs. Public so a custom style or action can reuse them.
 */
public object ToastSymbols {

    private fun symbol(name: String, vararg paths: String): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
        for (data in paths) {
            builder.addPath(pathData = PathParser().parsePathString(data).toNodes(), fill = SolidColor(Color.Black))
        }
        return builder.build()
    }

    /** The [ToastStatus.Normal] symbol: an "i" in a circle. */
    public val Info: ImageVector by lazy {
        symbol("Info", "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z")
    }

    /** The [ToastStatus.Warning] symbol: an exclamation mark in a triangle. */
    public val Warning: ImageVector by lazy {
        symbol("Warning", "M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z")
    }

    /** The [ToastStatus.Error] symbol: an exclamation mark in an octagon. */
    public val Error: ImageVector by lazy {
        symbol(
            "Error",
            "M15.73 3H8.27L3 8.27v7.46L8.27 21h7.46L21 15.73V8.27L15.73 3zM12 17.3c-.72 0-1.3-.58-1.3-1.3s.58-1.3 " +
                "1.3-1.3 1.3.58 1.3 1.3-.58 1.3-1.3 1.3zm1-4.3h-2V7h2v6z",
        )
    }

    /** The [ToastStatus.Notification] symbol: a bell. */
    public val Notification: ImageVector by lazy {
        symbol(
            "Notification",
            "M12 22c1.1 0 2-.9 2-2h-4c0 1.1.89 2 2 2zm6-6v-5c0-3.07-1.64-5.64-4.5-6.32V4c0-.83-.67-1.5-1.5-1.5s-1.5.67-" +
                "1.5 1.5v.68C7.63 5.36 6 7.92 6 11v5l-2 2v1h16v-1l-2-2z",
        )
    }

    /** A tick in a circle: a finished progress toast. */
    public val Success: ImageVector by lazy {
        symbol(
            "Success",
            "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-2 15l-5-5 1.41-1.41L10 14.17l7.59-" +
                "7.59L19 8l-9 9z",
        )
    }

    /** A cross in a circle: a cancelled progress toast, and the Cancel action. */
    public val Cancel: ImageVector by lazy {
        symbol(
            "Cancel",
            "M12 2C6.47 2 2 6.47 2 12s4.47 10 10 10 10-4.47 10-10S17.53 2 12 2zm5 13.59L15.59 17 12 13.41 8.41 17 7 " +
                "15.59 10.59 12 7 8.41 8.41 7 12 10.59 15.59 7 17 8.41 13.41 12 17 15.59z",
        )
    }

    /** A plain cross: the Cancel button on a progress toast. */
    public val Close: ImageVector by lazy {
        symbol("Close", "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z")
    }

    /** A circular arrow: the Retry button. */
    public val Retry: ImageVector by lazy {
        symbol(
            "Retry",
            "M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-" +
                ".82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z",
        )
    }

    /** A bin: the Delete action. */
    public val Delete: ImageVector by lazy {
        symbol("Delete", "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z")
    }

    /** A clock with a turning arrow: the Later action. */
    public val Later: ImageVector by lazy {
        symbol(
            "Later",
            "M13 3c-4.97 0-9 4.03-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-" +
                ".79-4.94-2.06l-1.42 1.42C8.27 19.99 10.51 21 13 21c4.97 0 9-4.03 9-9s-4.03-9-9-9zm-1 5v5l4.28 2.54.72-" +
                "1.21-3.5-2.08V8H12z",
        )
    }

    /** A crossed-out eye: the Hide action. */
    public val Hide: ImageVector by lazy {
        symbol(
            "Hide",
            "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-" +
                "7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 " +
                "12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 " +
                "1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 " +
                "0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z",
        )
    }

    /** The symbol drawn for [status] when a toast has no icon of its own. */
    public fun forStatus(status: ToastStatus): ImageVector = when (status) {
        ToastStatus.Normal -> Info
        ToastStatus.Warning -> Warning
        ToastStatus.Error -> Error
        ToastStatus.Notification -> Notification
    }
}
