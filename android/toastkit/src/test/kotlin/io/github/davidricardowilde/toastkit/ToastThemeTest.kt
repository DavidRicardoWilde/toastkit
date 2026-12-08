package io.github.davidricardowilde.toastkit

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ToastThemeTest {
    @Test
    fun testStandardThemeIsBuiltWithTheStandardTints() {
        val theme = ToastTheme.Standard
        assertNotNull(theme.tint)
        assertEquals(Color.Unspecified, theme.tint(ToastStatus.Warning))
    }

    @Test
    fun testStatusTintMapsEachStatus() {
        val tint = ToastTheme.statusTint(normal = Color.Red, error = Color.Blue)
        assertEquals(Color.Red, tint(ToastStatus.Normal))
        assertEquals(Color.Blue, tint(ToastStatus.Error))
        assertEquals(Color.Unspecified, tint(ToastStatus.Warning))
    }
}
