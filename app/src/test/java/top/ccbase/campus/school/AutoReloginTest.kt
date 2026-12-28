package top.ccbase.campus.school

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自动续登的前提判据与接线守卫（纯逻辑 / 源码级，不需要 Robolectric）。
 *
 * 真机链路（CAS 自动填表 + 验证码 OCR + 自动提交）没法在单测里跑，
 * 能钉住的是三条底线：不该登的时候绝不登、WebView 必须挂到窗口上（否则 postDelayed 不执行）、
 * 复用可见流程那一套登录脚本而不是另写一份。
 */
class AutoReloginTest {

    @Test
    fun `没开长期登录或没存门户账密时绝不自作主张去登`() {
        assertFalse(AutoRelogin.shouldAttempt(longLogin = false, hasPortalCred = true))
        assertFalse(AutoRelogin.shouldAttempt(longLogin = true, hasPortalCred = false))
        assertFalse(AutoRelogin.shouldAttempt(longLogin = false, hasPortalCred = false))
        assertTrue(AutoRelogin.shouldAttempt(longLogin = true, hasPortalCred = true))
    }

    @Test
    fun `自动续登复用可见登录那套 WebView 配置而不是另写一份登录脚本`() {
        val src = File("src/main/java/top/ccbase/campus/school/AutoRelogin.kt").readText()
        assertTrue("必须复用 configureSecureWebView（填表/验证码/提交都在那儿）",
            src.contains("configureSecureWebView("))
        assertTrue("必须从融合门户入口开始", src.contains("SchoolEntry.startUrl(profile)"))
        assertTrue("必须把 WebView 挂到窗口上（detached 的 postDelayed 不执行）",
            src.contains("root.addView(") && src.contains("alpha = 0f"))
        assertTrue("用完必须销毁", src.contains("wv.destroy()"))
        assertTrue("超时要有上限", src.contains("LOGIN_TIMEOUT_MS"))
    }

    @Test
    fun `会话过期的判据走 EamsAuthLost 而不是猜字符串`() {
        val src = File("src/main/java/top/ccbase/campus/school/AutoTimetableRefresh.kt").readText()
        assertTrue("必须显式捕获 EamsAuthLost 标成 sessionExpired", src.contains("catch (e: EamsAuthLost)"))
        assertTrue("结果要能区分会话过期", src.contains("sessionExpired"))
    }
}
