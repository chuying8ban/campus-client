package top.ccbase.campus.ui.theme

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
        assertEquals("石油红", "diy:102:1.0", AppearanceStore.accent.value)
        assertTrue("背景要进素材库并套上", AppearanceStore.background.value.startsWith("mat:app:"))
        assertEquals(0.62f, AppearanceStore.bgAlpha.value, 0.001f)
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
        assertEquals("diy:102:1.0", AppearanceStore.accent.value)
        assertTrue(AppearanceStore.background.value.startsWith("mat:app:"))
    }
}
