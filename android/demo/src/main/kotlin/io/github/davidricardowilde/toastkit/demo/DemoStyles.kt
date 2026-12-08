package io.github.davidricardowilde.toastkit.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.davidricardowilde.toastkit.ToastIconImage
import io.github.davidricardowilde.toastkit.ToastStatus
import io.github.davidricardowilde.toastkit.ToastStyle
import io.github.davidricardowilde.toastkit.ToastStyleConfiguration
import io.github.davidricardowilde.toastkit.ToastTheme

/**
 * A style written from scratch: a solid banner coloured by status, ignoring the theme's
 * surfaces entirely.
 */
object BannerToastStyle : ToastStyle {
    @Composable
    override fun Content(configuration: ToastStyleConfiguration) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (configuration.isLifted) 0.85f else 1f)
                .background(color(configuration.status), RoundedCornerShape(14.dp))
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToastIconImage(configuration.icon, tint = Color.White, size = 22.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(configuration.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                configuration.message?.let {
                    Text(it, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (configuration.isTappable) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Color.White)
            }
        }
    }

    private fun color(status: ToastStatus): Color = when (status) {
        ToastStatus.Normal -> DemoColors.Indigo
        ToastStatus.Warning -> DemoColors.Orange
        ToastStatus.Error -> DemoColors.Red
        ToastStatus.Notification -> DemoColors.Teal
    }
}

object DemoColors {
    val Indigo = Color(0xFF5856D6)
    val Orange = Color(0xFFFF9500)
    val Red = Color(0xFFFF3B30)
    val Teal = Color(0xFF30B0C7)
    val Yellow = Color(0xFFFFCC00)
    val Pink = Color(0xFFFF2D55)
    val Purple = Color(0xFFAF52DE)
}

/** An app palette adopted through `statusTint`, plus a few type and shape tokens. */
val BrandToastTheme: ToastTheme = ToastTheme(
    titleFont = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    tint = ToastTheme.statusTint(
        normal = DemoColors.Teal,
        warning = DemoColors.Yellow,
        error = DemoColors.Pink,
        notification = DemoColors.Purple,
    ),
    cornerRadius = 14.dp,
)

fun StyleChoice.toastStyle(): ToastStyle = when (this) {
    StyleChoice.Glass -> ToastStyle.Glass
    StyleChoice.Plain -> ToastStyle.Plain
    StyleChoice.Custom -> BannerToastStyle
}

val ToastStatus.displayName: String
    get() = when (this) {
        ToastStatus.Normal -> "Normal"
        ToastStatus.Warning -> "Warning"
        ToastStatus.Error -> "Error"
        ToastStatus.Notification -> "Notification"
    }
