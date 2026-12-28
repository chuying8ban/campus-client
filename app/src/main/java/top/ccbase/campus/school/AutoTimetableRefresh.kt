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
import top.ccbase.campus.net.EamsAuthLost
import top.ccbase.campus.net.EamsClient
import top.ccbase.campus.net.Net

/** 自动核对的结果。要能分清「成功」「会话过期」「其他失败」—— 会话过期才该走 [AutoRelogin]。 */
sealed class AutoRefreshResult {
    data class Updated(val message: String, val imported: Boolean) : AutoRefreshResult()
    data class Failed(val message: String, val sessionExpired: Boolean) : AutoRefreshResult()
}

/**
 * 开了「长期登录」之后：每次打开 App / 回到前台，用本机 CookieManager 里的会话
 * 自动去教务拉一次课表（纯 HTTP，不开 WebView、不碰密码）。
 *
 * 会话过期（教务 302 到登录页 / 拿不到学期）→ 返回 `Failed(sessionExpired = true)`，
 * 调用方据此交给 [AutoRelogin] 用不可见 WebView 自动续登；
 * 没开长期登录时返回 null（什么都不做）。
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

    suspend fun refresh(ctx: Context, db: CampusDb): AutoRefreshResult? = withContext(Dispatchers.IO) {
        if (!SchoolSession.longLogin(ctx)) return@withContext null
        val cookies = cookieHeader()
        // 长期登录开着但本机一个会话 cookie 都没有 = 会话已经没了（同样属于「会话过期」）。
        if (cookies.isEmpty()) {
            return@withContext AutoRefreshResult.Failed(
                "自动核对失败：教务会话已过期，需要重新登录", true,
            )
        }
        try {
            val c = EamsClient(Net.dial).apply { useCookies(cookies) }
            val json = c.fetchTimetableJson()
            val arr = activitiesFrom(json) ?: throw IllegalStateException("课表解析失败")
            val r = EamsLocalImport.import(db, arr.toString())
            // 顺手把考试 / 成绩单（含每门课明细与 GPA 排名）也刷一次：同样纯 HTTP，失败不影响课表。
            // 不加这一步，装了新版也得等用户手动点一次「更新课表」才看得到成绩明细。
            runCatching {
                // 3.5.16：成绩/考试顺手刷新改成 6 小时一次 —— 每次回前台都刷 4 个接口 + 写库，
                // 用久了发卡（用户反馈「越用越卡顿」）。手动点更新仍会立刻刷。
                val sp = ctx.getSharedPreferences("auto_refresh", android.content.Context.MODE_PRIVATE)
                val last = sp.getLong("records_at", 0L)
                if (System.currentTimeMillis() - last > 6 * 3600_000L) {
                    val harvest = c.fetchRecordsHarvest()
                    if (harvest != null && SchoolRecordsCache.save(db, harvest)) {
                        sp.edit().putLong("records_at", System.currentTimeMillis()).apply()
                    }
                }
            }
            // 顺手把会话再写一遍 400 天（教务可能在响应里换了 SESSION 值）
            runCatching { SchoolCookie.persistSession(SchoolRegistry.cupk, days = 400) }
            // 只要这次拉取+解析成功，就算「今天核对过了」——哪怕课表没变化
            // （以前只在 imported=true 时打标，课表没变的日子顶部一直显示「还没核对」，2026-12-27 用户踩到）
            DailyTimetableCheck.markUpdated(ctx)
            val msg = if (r.imported)
                "已自动更新课表：${r.counts["courses"] ?: 0} 门课 · ${r.counts["slots"] ?: 0} 个时段"
            else "课表没变（已核对）"
            PlanApplier.recordCheck(db, msg)
            AutoRefreshResult.Updated(msg, r.imported)
        } catch (e: EamsAuthLost) {
            // 302 到登录页 / 拿不到学期 / 返回的不是 JSON —— 教务会话失效
            AutoRefreshResult.Failed(
                "自动核对失败：${e.message ?: "教务会话已过期"}", true,
            )
        } catch (e: Exception) {
            val msg = "自动核对失败：${e.message ?: "会话可能已过期，点「更新课表」重新登录"}"
            runCatching { PlanApplier.recordCheck(db, msg) }
            AutoRefreshResult.Failed(msg, false)
        }
    }
}
