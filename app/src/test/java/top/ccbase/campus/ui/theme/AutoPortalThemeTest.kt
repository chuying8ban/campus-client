package top.ccbase.campus.ui.theme

import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.ccbase.campus.CampusApplication

/**
 * 3.5.5：装新版后**强制**自动套一次「融合门户」主题（不管之前是什么外观），套过一次后不再抢。
 * 3.5.4 的守卫「只套出厂默认」把深色+琥珀+雪夜背景的自己挡在门外（用户反馈"主题依然没变"）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AutoPortalThemeTest {

    private fun app() = ApplicationProvider.getApplicationContext<CampusApplication>()

    private fun reset(theme: String, accent: String) {
        val a = app()
        a.getSharedPreferences("auto_theme", 0).edit().clear().commit()
        AppearanceStore.setTheme(a, theme)
        AppearanceStore.setAccent(a, accent)
        AppearanceStore.setBackground(a, AppearanceStore.BG_SOLID)
    }

    @Test
    fun `出厂默认时自动套融合门户且只套一次`() {
        val a = app()
        reset(AppearanceStore.DARK, AccentSpec.DEFAULT)
        AutoPortalTheme.maybeApply(a)

        assertEquals("浅色", AppearanceStore.LIGHT, AppearanceStore.theme.value)
        assertEquals("石油红", SKIN_CUPK, AppearanceStore.accent.value)
        assertTrue("背景要进素材库并套上", AppearanceStore.background.value.startsWith("mat:app:"))
        assertEquals(0.62f, AppearanceStore.bgAlpha.value, 0.001f)
        assertEquals("桌面小组件也要跟着换", "cupk", top.ccbase.campus.widget.WidgetThemes.spec(a))
        assertTrue(a.getSharedPreferences("auto_theme", 0).getBoolean("portal_applied_v2", false))

        // 之后用户自己改主题，不再被抢回去
        AppearanceStore.setAccent(a, "preset:ocean")
        AutoPortalTheme.maybeApply(a)
        assertEquals("preset:ocean", AppearanceStore.accent.value)
    }

    @Test
    fun `之前自己挑过深色琥珀的用户也强制切一次`() {
        val a = app()
        reset(AppearanceStore.DARK, "preset:amber")
        AutoPortalTheme.maybeApply(a)
        assertEquals(AppearanceStore.LIGHT, AppearanceStore.theme.value)
        assertEquals(SKIN_CUPK, AppearanceStore.accent.value)
        assertTrue(AppearanceStore.background.value.startsWith("mat:app:"))
    }

    @Test
    fun `中石大特色皮肤的语义色在浅底上对比度达标且主色是石油红`() {
        val c = CupkPaletteLight
        fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
            val la = a.luminance().toDouble(); val lb = b.luminance().toDouble()
            val hi = maxOf(la, lb); val lo = minOf(la, lb)
            return (hi + 0.05) / (lo + 0.05)
        }
        listOf(c.violet, c.cyan, c.magenta, c.amber, c.red, c.green).forEach {
            assertTrue("对比度不足：$it", contrast(it, c.bg) >= 4.5)
        }
        assertEquals("主色是石油红", androidx.compose.ui.graphics.Color(0xFFB3261E), paletteWithAccent(LightPalette, SKIN_CUPK).violet)
    }
}
