package tw.jackle.sayit.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import tw.jackle.sayit.core.storage.AppearanceMode

/**
 * 視覺色票直接對齊 ios/Shared/KeyboardTokens.swift（docs/demos/ios-keyboard/v2.html）。
 */
data class KeyboardPalette(
    val panel: Int,
    val bodyBg: Int,
    val key: Int,
    val ink: Int,
    val function: Int,
    val functionInk: Int,
    val primary: Int,
    val primaryInk: Int,
    val hint: Int,
    val secondary: Int,
    val capsule: Int,
    val capsuleInk: Int,
    val toggleTrack: Int,
    val toggleThumb: Int,
    val toggleOn: Int,
    val toggleOff: Int,
    val tabOn: Int,
    val tabInk: Int,
    val tabOff: Int,
    val card: Int,
    val cardInk: Int,
    val cardSecondary: Int,
    val warning: Int,
    val warningBg: Int,
    val success: Int,
    val successBg: Int,
    val line: Int,
    val recording: Int,
) {
    companion object {
        private fun argb(alpha: Float, rgb: Int): Int {
            val a = (alpha * 255f).toInt().coerceIn(0, 255)
            return Color.argb(a, (rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF)
        }

        private fun rgb(value: Int): Int = argb(1f, value)

        val Light = KeyboardPalette(
            panel = rgb(0x1C2838),
            bodyBg = rgb(0x354151),
            key = rgb(0x636D79),
            ink = rgb(0xF6F5F1),
            function = rgb(0x636D79),
            functionInk = rgb(0xF6F5F1),
            primary = rgb(0x3479DE),
            primaryInk = rgb(0xFFFFFF),
            hint = rgb(0xDCDAD3),
            secondary = rgb(0x9AA5B5),
            capsule = rgb(0x3479DE),
            capsuleInk = rgb(0xFFFFFF),
            toggleTrack = argb(0.20f, 0x000000),
            toggleThumb = rgb(0x636D79),
            toggleOn = rgb(0xF6F5F1),
            toggleOff = rgb(0x9AA5B5),
            tabOn = rgb(0x636D79),
            tabInk = rgb(0xF6F5F1),
            tabOff = rgb(0x9AA5B5),
            card = rgb(0x354151),
            cardInk = rgb(0xF6F5F1),
            cardSecondary = rgb(0x9AA5B5),
            warning = rgb(0xFFB4A3),
            warningBg = rgb(0x3A1F19),
            success = rgb(0xB9DCA6),
            successBg = rgb(0x243020),
            line = argb(0.22f, 0xFFFFFF),
            recording = rgb(0xFF967F),
        )

        val Dark = KeyboardPalette(
            panel = rgb(0x1C2838),
            bodyBg = rgb(0x354151),
            key = rgb(0x636D79),
            ink = rgb(0xF6F5F1),
            function = rgb(0x636D79),
            functionInk = rgb(0xF6F5F1),
            primary = rgb(0x3479DE),
            primaryInk = rgb(0xFFFFFF),
            hint = rgb(0xDCDAD3),
            secondary = rgb(0x9AA5B5),
            capsule = rgb(0x3479DE),
            capsuleInk = rgb(0xFFFFFF),
            toggleTrack = argb(0.20f, 0x000000),
            toggleThumb = rgb(0x636D79),
            toggleOn = rgb(0xF6F5F1),
            toggleOff = rgb(0x9AA5B5),
            tabOn = rgb(0x636D79),
            tabInk = rgb(0xF6F5F1),
            tabOff = rgb(0x9AA5B5),
            card = rgb(0x354151),
            cardInk = rgb(0xF6F5F1),
            cardSecondary = rgb(0xD5D2CA),
            warning = rgb(0xFFB4A3),
            warningBg = rgb(0x3A1F19),
            success = rgb(0xB9DCA6),
            successBg = rgb(0x243020),
            line = argb(0.22f, 0xFFFFFF),
            recording = rgb(0xFF967F),
        )

        fun resolve(context: Context, mode: AppearanceMode): KeyboardPalette {
            val isDark = when (mode) {
                AppearanceMode.DARK -> true
                AppearanceMode.LIGHT -> false
                AppearanceMode.SYSTEM -> {
                    val mask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    mask == Configuration.UI_MODE_NIGHT_YES
                }
            }
            return if (isDark) Dark else Light
        }
    }
}
