package top.ccbase.campus.school

import android.content.Context
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.ccbase.campus.alarm.DailyTimetableCheck
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.data.local.EamsLocalImport
import top.ccbase.campus.data.remote.PlanApplier
import top.ccbase.campus.domain.activitiesFrom
import top.ccbase.campus.net.EamsClient
import top.ccbase.campus.net.Net
import java.net.URI

/**
 * 开了「长期登录」之后：每次打开 App / 回到前台，用本机 CookieManager 里的会话
 * 自动去教务拉一次课表（纯 HTTP，不开 WebView、不碰密码）。
 *
 * 会话过期（教务 302 到登录页 / 拿不到学期）→ 留痕「登录已过期」，提示用户点一次「更新课表」。
 */
object AutoTimetableRefresh {

    private fun cookieHeader(): Map<String, String> {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (p in listOf("/", "/student")) {
            val h = runCatching { cm.getCookie("https://eams.cupk.edu.cn$p") }.getOrNull().orEmpty()
            h.split(';').forEach { part ->
                val kv = part.trim()
                val eq = kv.indexOf('=')
                if (eq > 0) out[kv.substring(0, eq).trim()] = kv.substring(eq + 1).trim()
            }
        }
        return out
    }

    /** 返回一句给人看的结果；没开长期登录 / 没会话时返回 null（什么都不做）。 */
    suspend fun refresh(ctx: Context, db: CampusDb): String? = withContext(Dispatchers.IO) {
        if (!SchoolSession.longLogin(ctx)) return@withContext null
        val cookies = cookieHeader()
        if (cookies.isEmpty()) return@withContext null
        try {
            val c = EamsClient(Net.dial).apply { useCookies(cookies) }
            val json = c.fetchTimetableJson()
            val arr = activitiesFrom(json) ?: throw IllegalStateException("课表解析失败")
            val r = EamsLocalImport.import(db, arr.toString())
            // 顺手把会话再写一遍 400 天（教务可能在响应里换了 SESSION 值）
            runCatching { SchoolCookie.persistSession(SchoolRegistry.cupk, days = 400) }
            // 只要这次拉取+解析成功，就算「今天核对过了」——哪怕课表没变化
            // （以前只在 imported=true 时打标，课表没变的日子顶部一直显示「还没核对」，2026-12-27 用户踩到）
            DailyTimetableCheck.markUpdated(ctx)
            val msg = if (r.imported)
                "已自动更新课表：${r.counts["courses"] ?: 0} 门课 · ${r.counts["slots"] ?: 0} 个时段"
            else "课表没变（已核对）"
            PlanApplier.recordCheck(db, msg)
            msg
        } catch (e: Exception) {
            val msg = "自动核对失败：${e.message ?: "会话可能已过期，点「更新课表」重新登录"}"
            runCatching { PlanApplier.recordCheck(db, msg) }
            msg
        }
    }
}
