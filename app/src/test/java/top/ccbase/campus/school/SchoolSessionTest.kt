package top.ccbase.campus.school
import android.content.Context
import android.webkit.CookieManager
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class SchoolSessionTest {
 private val ctx:Context=ApplicationProvider.getApplicationContext()
 @Before fun reset(){SchoolSession.forget(ctx)}
 @After fun clean(){SchoolSession.forget(ctx)}
 @Test fun `不同学校记住开关隔离且兼容旧键`() {
  ctx.getSharedPreferences("school_session_consent",Context.MODE_PRIVATE).edit().clear().putBoolean("remember",true).commit()
  val other=SchoolRegistry.cupk.copy(id="synthetic",origin="https://synthetic.example.org")
  Assert.assertTrue(SchoolSession.remembered(ctx))
  Assert.assertFalse(SchoolSession.remembered(ctx,other))
  SchoolSession.setRemembered(ctx,true,other)
  SchoolSession.forget(ctx,other)
  Assert.assertTrue(SchoolSession.remembered(ctx))
  Assert.assertFalse(SchoolSession.remembered(ctx,other))
  SchoolSession.forget(ctx)
  Assert.assertFalse(SchoolSession.remembered(ctx))
 }
 @Test fun `默认不记住且开启不删除学校会话`() {
  Assert.assertFalse(SchoolSession.remembered(ctx))
  CookieManager.getInstance().setCookie("https://eams.cupk.edu.cn/student/","SESSION=dummy; Path=/student/")
  SchoolSession.setRemembered(ctx,true)
  Assert.assertTrue(SchoolSession.remembered(ctx))
  SchoolSession.flush()
  Assert.assertTrue(CookieManager.getInstance().getCookie("https://eams.cupk.edu.cn/student/").contains("SESSION=dummy"))
 }
 @Test fun `忘记登录清学校路径但不影响其他网站`() {
  val cm=CookieManager.getInstance()
  cm.setCookie("https://eams.cupk.edu.cn/student/","SESSION=dummy; Path=/student/")
  cm.setCookie("https://example.org/","test=kept; Path=/")
  SchoolSession.setRemembered(ctx,true)
  SchoolSession.forget(ctx)
  org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
  Assert.assertFalse(SchoolSession.remembered(ctx))
  // RoboCookieManager discards expired Set-Cookie before removing existing cookies.
  // Verify the real scoped expiration payload instead of relying on that broken shadow.
  val removals=mutableListOf<Pair<String,String>>()
  SchoolCookie.clear(expire={u,v->removals.add(u to v)})
  org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
  Assert.assertTrue(removals.any{it.first.endsWith("/student/") && it.second.startsWith("SESSION=;") && it.second.contains("Max-Age=0")})
  Assert.assertTrue(removals.all{it.first.startsWith("https://eams.cupk.edu.cn")})
  Assert.assertTrue(cm.getCookie("https://example.org/").contains("test=kept"))
 }
 @Test fun `长期登录默认关_开启会连着记住会话_忘记时一起清`() {
  Assert.assertFalse(SchoolSession.longLogin(ctx))
  SchoolSession.setLongLogin(ctx, true)
  Assert.assertTrue(SchoolSession.longLogin(ctx))
  Assert.assertTrue("长期登录必须同时打开记住会话", SchoolSession.remembered(ctx))
  SchoolSession.forget(ctx)
  Assert.assertFalse(SchoolSession.longLogin(ctx))
  Assert.assertFalse(SchoolSession.remembered(ctx))
 }
 @Test fun `长期登录的会话 cookie 按 400 天写_普通只有 30 天`() {
  val cm = CookieManager.getInstance()
  cm.setCookie("https://eams.cupk.edu.cn/student/", "SESSION=dummy; Path=/student/")
  val out = mutableListOf<String>()
  SchoolCookie.persistSession(days = 400L, set = { _, spec -> out.add(spec) })
  val spec = out.firstOrNull { it.startsWith("SESSION=") }
  Assert.assertNotNull("要把会话 cookie 改写成持久 cookie", spec)
  Assert.assertTrue("长期登录应写 400 天（Chromium 上限）", spec!!.contains("Max-Age=${400 * 86400}"))
  val out2 = mutableListOf<String>()
  SchoolCookie.persistSession(days = 30L, set = { _, spec2 -> out2.add(spec2) })
  Assert.assertTrue(out2.first { it.startsWith("SESSION=") }.contains("Max-Age=${30 * 86400}"))
 }
}
