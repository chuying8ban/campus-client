package top.ccbase.campus.ui.theme

import android.content.Context
import android.util.Log

/**
 * 装 3.5.4 后**自动**把主题切成「融合门户」（2026-12-28 用户：「主题咋不是新的，你自动切成新主题」）：
 *   明暗=浅色、强调色=石油红（diy:102:1.0，与 dl.ccbase.top/themes/index.json 的 portal 那套一致）、
 *   背景=随包带的蓝天白云图（assets/themes/portal_bg.jpg，1080×1920，不联网）、浓淡 62%。
 *
 * 只做一次（pref 标记 `portal_applied_v2`）。**3.5.5 改成强制套**（2026-12-28 用户：「主题依然没变」）：
 * 3.5.4 只在「出厂默认外观」时才套，而他是深色+琥珀+雪夜背景（自己挑过），守卫直接跳过，
 * 于是他压根没看见新主题。现在不管当前是什么外观，装新版后第一次启动一律切到融合门户一次；
 * 之后用户在「外观」里自己换什么，都不会再被抢回来。
 * 背景走 GalleryApply.apply（套用即入本地素材库），离线也能成。
 */
object AutoPortalTheme {

    private const val TAG = "AutoPortalTheme"
    private const val PREFS = "auto_theme"
    private const val K_DONE = "portal_applied_v2"
    private const val ASSET = "themes/portal_bg.jpg"

    fun maybeApply(ctx: Context) {
        val app = ctx.applicationContext
        val p = runCatching { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull() ?: return
        if (p.getBoolean(K_DONE, false)) return
        applyNow(app)
    }

    /**
     * 立刻套一次「融合门户」（不管之前什么外观、不管标记）—— 外观页那张「中石大特色主题」卡也走这里。
     * 返回是否整套成功（背景没入库时浅色+石油红已经切了，但返回 false 让界面能提示）。
     */
    fun applyNow(ctx: Context): Boolean {
        val app = ctx.applicationContext
        val p = runCatching { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()

        val bytes = runCatching { app.assets.open(ASSET).use { it.readBytes() } }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            Log.w(TAG, "portal_bg 资产读不到，跳过自动主题")
            return false
        }
        AppearanceStore.setTheme(app, AppearanceStore.LIGHT)
        AppearanceStore.setAccent(app, SKIN_CUPK)
        val r = runCatching { GalleryApply.apply(app, "background", "融合门户", bytes, "image/jpeg") }.getOrNull()
        if (r == null || !r.ok) {
            // 背景没进库：浅色 + 石油红已经切了，背景下次启动再试（不标完成）
            Log.w(TAG, "背景入库失败：${r?.error}")
            return false
        }
        AppearanceStore.setBgAlpha(app, 0.62f)   // 必须在 setBackground 之后（换类别会把浓淡重置回 50%）
        TextTint.set(app, TextTint.AUTO)
        // 小组件那份字色也归零：以前单独挑过白字，浅底浅字糊成一片（2026-12-28 截图）
        TextTint.setWidget(app, TextTint.AUTO)
        // 皮肤是全局的：桌面小组件一起换（用户 2026-12-28：「从 app 内部到小部件都要切换」）
        runCatching {
            top.ccbase.campus.widget.WidgetThemes.set(app, "cupk")
            top.ccbase.campus.widget.TodayWidgetProvider.refresh(app)
        }
        p?.edit()?.putBoolean(K_DONE, true)?.apply()
        return true
    }
}
