package top.ccbase.campus.school

import android.app.Activity
import android.content.Context
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.ccbase.campus.alarm.DailyTimetableCheck
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.data.local.EamsLocalImport
import top.ccbase.campus.data.remote.PlanApplier
import top.ccbase.campus.domain.activitiesFrom
import top.ccbase.campus.widget.AppForeground

/**
 * 长期登录的「自动续登」（2026-12-28 用户要的）。
 *
 * 进 App 时 [AutoTimetableRefresh] 用本机 Cookie 直接问教务；一旦教务把会话判过期
 * （302 到登录页 / 拿不到学期，即 EamsAuthLost），就在这里开一个**不可见的 WebView**：
 *
 *   融合门户 SSO → (CAS 票据失效时) 统一身份认证页
 *   → 自动填账号密码 → 验证码图片 → 服务器 OCR → 自动提交
 *   → 回到教务拿到新 SESSION → 重读课表 / 学籍 / 考试 / 成绩(含明细) / 培养方案 → 销毁 WebView
 *
 * 全程不弹界面、不用用户点。前提三条，缺一直接返回 null（什么都不做）：
 *   ① 开了「长期登录」；② Keystore 里存着融合门户的账号密码（[CredentialVault.Realm.PORTAL]）；
 *   ③ 有前台 Activity 可以挂这个 WebView —— **detached 的 View `postDelayed` 在 Android 上不会执行**
 *      （View.post 没 attachInfo 时把 Runnable 排进 RunQueue，等 attach 才跑），而登录页的
 *      自动填表/验证码轮询全靠 postDelayed。所以挂成 1×1 全透明视图，用户看不见。
 *
 * 每次尝试的结果都写进「我的」页的核对记录（[PlanApplier.recordCheck]）：自动的事也要留痕。
 */
object AutoRelogin {

    private const val TAG = "AutoRelogin"
    const val LOGIN_TIMEOUT_MS = 90_000L
    /** 3.5.16：失败后 10 分钟内不重试；同一时刻只允许一次（隐藏 WebView 每次起都挺重）。 */
    private const val MIN_INTERVAL_MS = 10 * 60_000L
    @Volatile private var lastAttemptAt = 0L
    @Volatile private var inFlight = false

    /**
     * 纯判据（可单测）：没有长期登录 / 一个账密都没存时绝不自作主张去登。
     * 3.5.5：门户账密或教务直登账密存了任意一份都算有（以前只认门户那份，只存过教务密码的人
     * 永远续不上 —— 2026-12-28 用户「融合门户教务系统依然没有自动登录」）。
     */
    fun shouldAttempt(longLogin: Boolean, hasAnyCred: Boolean): Boolean = longLogin && hasAnyCred

    /**
     * 尝试自动续登。返回一句给人看的结果（调用方/记录里能看到）；
     * 条件不满足时返回 null，什么都不做。
     */
    suspend fun attempt(ctx: Context, db: CampusDb, timeoutMs: Long = LOGIN_TIMEOUT_MS): String? {
        val app = ctx.applicationContext
        val portal = runCatching { CredentialVault.load(app, CredentialVault.Realm.PORTAL) }.getOrNull()
        val eamsCred = runCatching { CredentialVault.load(app, CredentialVault.Realm.EAMS) }.getOrNull()
        val hasPortal = portal?.second?.isNotBlank() == true
        val hasEams = eamsCred?.second?.isNotBlank() == true
        if (!shouldAttempt(SchoolSession.longLogin(app), hasPortal || hasEams)) return null
        val now = System.currentTimeMillis()
        if (inFlight || now - lastAttemptAt < MIN_INTERVAL_MS) return null
        inFlight = true
        lastAttemptAt = now
        // 有门户账密 → 走融合门户（默认）；只有教务账密 → 走备用入口「教务直登」
        val usePortal = hasPortal
        val profile = SchoolRegistry.cupk
        val activity = AppForeground.currentActivity() ?: return null
        val gate = PageGate()
        var lastError: String? = null
        var bounced = false

        val wv: WebView? = withContext(Dispatchers.Main) {
            runCatching {
                // 这一趟是「会话已过期」触发的：先清掉教务那张死会话 cookie（门户 CAS 票据保留，
                // 票据还有效时 CAS 会静默放行，根本不弹登录页）。不清的话 hasSession 会被死 cookie
                // 骗成 true，导致不等真登录就去读课表。
                runCatching { SchoolCookie.clear(profile.host) }
                WebView(activity).also { v ->
                    configureSecureWebView(
                        wv = v,
                        gate = gate,
                        profile = profile,
                        onDiagnostic = { Log.d(TAG, it) },
                        onLegacyLoginPage = {
                            // 被甩到老教务登录页 → 改道融合门户（一次，避免来回打转）。
                            // 只有教务账密那次本来就走直登入口，不改道。
                            if (usePortal && !bounced) {
                                bounced = true
                                v.loadUrl(SchoolEntry.startUrl(profile))
                            }
                        },
                        onPortalLoginPage = {},
                        onError = { lastError = it },
                    )
                    applySchoolBrowserMode(v, desktop = false)
                    attach(activity, v)
                }
            }.onFailure { Log.w(TAG, "创建不可见 WebView 失败", it) }.getOrNull()
        }
        if (wv == null) {
            inFlight = false
            val msg = "自动续登无法开始：创建后台登录页失败"
            record(db, msg)
            return msg
        }

        try {
            withContext(Dispatchers.Main) {
                wv.loadUrl(if (usePortal) SchoolEntry.startUrl(profile) else profile.backupLoginUrl)
            }
            val loggedIn = withContext(Dispatchers.Main) { awaitLogin(wv, profile, timeoutMs) }
            if (!loggedIn) {
                val msg = "自动续登未完成：等了 ${timeoutMs / 1000} 秒还没登上" +
                    (lastError?.let { "（$it）" } ?: "（验证码可能没认出来，点「更新课表」手动登一次）")
                record(db, msg)
                return msg
            }
            // 长期登录：新会话与 CAS 票据再写 400 天
            if (SchoolSession.remembered(app, profile)) {
                runCatching { SchoolCookie.persistSession(profile, days = 400) }
            }

            // 等页面落稳（登录跳转/课表页脚本渲染）再读，不然刚拿上 SESSION 时页面还没就绪
            delay(900)
            val json = withContext(Dispatchers.Main) { wv.extractTimetableJson(gate, profile) }
            val arr = activitiesFrom(json) ?: throw IllegalStateException("课表解析失败")
            val r = withContext(Dispatchers.IO) { EamsLocalImport.import(db, arr.toString()) }

            // 学籍 / 考试 / 成绩（含明细与 GPA 排名） / 培养方案：同一次会话里顺手读，失败不影响主流程
            runCatching {
                val prof = withContext(Dispatchers.Main) { wv.extractEamsProfile() }
                if (prof != null) withContext(Dispatchers.IO) { SchoolProfileCache.save(db, prof) }
            }
            runCatching {
                val rec = withContext(Dispatchers.Main) { wv.extractEamsRecords() }
                if (rec != null) withContext(Dispatchers.IO) { SchoolRecordsCache.save(db, rec) }
            }
            runCatching {
                val prog = withContext(Dispatchers.Main) { wv.extractEamsProgram() }
                if (prog != null) withContext(Dispatchers.IO) { SchoolProgramCache.save(db, prog) }
            }

            SchoolSession.flush()
            DailyTimetableCheck.markUpdated(app)
            val msg = if (r.imported)
                "已自动续登并更新课表：${r.counts["courses"] ?: 0} 门课 · ${r.counts["slots"] ?: 0} 个时段"
            else "已自动续登（课表没变）"
            record(db, msg)
            return msg
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = "自动续登后读取课表失败：${e.message ?: e.javaClass.simpleName}"
            record(db, msg)
            return msg
        } finally {
            withContext(NonCancellable + Dispatchers.Main) {
                runCatching { detach(wv) }
                runCatching { wv.stopLoading() }
                runCatching { wv.destroy() }
            }
            inFlight = false
        }
    }

    private suspend fun record(db: CampusDb, msg: String) {
        withContext(Dispatchers.IO) { runCatching { PlanApplier.recordCheck(db, msg) } }
    }

    /** 等教务发下新的 SESSION（而且当前停留的不是统一身份认证登录页）。 */
    private suspend fun awaitLogin(wv: WebView, profile: SchoolProfile, timeoutMs: Long): Boolean {
        var waited = 0L
        while (waited < timeoutMs) {
            delay(500)
            waited += 500
            val onPortal = wv.url.orEmpty().contains("cas.cupk.edu.cn")
            if (SchoolCookie.hasSession(profile) && !onPortal) return true
        }
        return false
    }

    /** 把 WebView 以 1×1 全透明挂到窗口上：视图必须 attach，postDelayed 才会真的执行。 */
    private fun attach(activity: Activity, wv: WebView) {
        val root = activity.window?.decorView as? ViewGroup ?: return
        wv.alpha = 0f
        wv.isClickable = false
        wv.isFocusable = false
        wv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
        root.addView(wv, ViewGroup.LayoutParams(1, 1))
    }

    private fun detach(wv: WebView) {
        (wv.parent as? ViewGroup)?.removeView(wv)
    }
}
