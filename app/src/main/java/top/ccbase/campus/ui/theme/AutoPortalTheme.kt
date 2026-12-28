package top.ccbase.campus.ui.theme

import android.content.Context
import android.util.Log

/**
 * 装 3.5.4 后**自动**把主题切成「融合门户」（2026-12-28 用户：「主题咋不是新的，你自动切成新主题」）：
 *   明暗=浅色、强调色=石油红（diy:102:1.0，与 dl.ccbase.top/themes/index.json 的 portal 那套一致）、
 *   背景=随包带的蓝天白云图（assets/themes/portal_bg.jpg，1080×1920，不联网）、浓淡 62%。
 *
 * 只做一次（pref 标记）；且只在用户还停在出厂默认（深色/默认紫/纯色背景）时才抢 —— 已经自己挑过
 * 主题/背景的人不覆盖。背景走 GalleryApply.apply（套用即入本地素材库），离线也能成。
 */
object AutoPortalTheme {

    private const val TAG = "AutoPortalTheme"
    private const val PREFS = "auto_theme"
    private const val K_DONE = "portal_applied_v1"
    private const val ASSET = "themes/portal_bg.jpg"

    fun maybeApply(ctx: Context) {
        val app = ctx.applicationContext
        val p = runCatching { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull() ?: return
        if (p.getBoolean(K_DONE, false)) return

        val untouched = AppearanceStore.read(app) == AppearanceStore.DARK &&
            AppearanceStore.accentOf(app) == AccentSpec.DEFAULT &&
            AppearanceStore.backgroundOf(app) == AppearanceStore.BG_SOLID
        if (!untouched) {
            // 用户已经自己改过外观：尊重他的选择，标记做完别再来
            p.edit().putBoolean(K_DONE, true).apply()
            return
        }

        val bytes = runCatching { app.assets.open(ASSET).use { it.readBytes() } }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            Log.w(TAG, "port_a_bg 资产读不到，跳过自动主题")
            return
        }
        AppearanceStore.setTheme(app, AppearanceStore.LIGHT)
        AppearanceStore.setAccent(app, "diy:102:1.0")
        val r = runCatching { GalleryApply.apply(app, "background", "融合门户", bytes, "image/jpeg") }.getOrNull()
        if (r == null || !r.ok) {
            // 背景没进库也别卡在默认紫：至少浅色 + 石油红（下次启动再试背景）
            Log.w(TAG, "背景入库失败：${r?.error}")
            return
        }
        AppearanceStore.setBgAlpha(app, 0.62f)   // 必须在 setBackground 之后（换类别会把浓淡重置回 50%）
        TextTint.set(app, TextTint.AUTO)
        p.edit().putBoolean(K_DONE, true).apply()
    }
}
