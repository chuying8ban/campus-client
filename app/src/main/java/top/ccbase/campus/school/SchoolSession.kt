package top.ccbase.campus.school

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import top.ccbase.campus.net.EamsClient

/** Only stores consent. School cookies remain in Android WebView's private store. */
object SchoolSession {
 private fun prefs(ctx: Context) = ctx.getSharedPreferences("school_session_consent", Context.MODE_PRIVATE)
 fun remembered(ctx: Context, profile: SchoolProfile = SchoolRegistry.cupk): Boolean = prefs(ctx).getBoolean("remember_${profile.id}", if(profile.id==SchoolRegistry.cupk.id) prefs(ctx).getBoolean("remember",false) else false)
 fun setRemembered(ctx: Context, enabled: Boolean, profile: SchoolProfile = SchoolRegistry.cupk) {
  prefs(ctx).edit().putBoolean("remember_${profile.id}", enabled).commit()
  if (!enabled) forget(ctx,profile)
 }
 /**
  * 「长期登录」（2026-12-25 用户要的手选项）：勾上以后会话/CAS 票据按浏览器允许的最长寿命存
  * （Chromium 把 Cookie 上限钳在 400 天），并且要求同时记住门户账密 —— 票据真过期时靠
  * 「自动填表 + 自动认验证码 + 自动提交」把那一次登录也做掉，用户不用再手动登。
  */
 fun longLogin(ctx: Context, profile: SchoolProfile = SchoolRegistry.cupk): Boolean =
  prefs(ctx).getBoolean("long_login_${profile.id}", false)
 fun setLongLogin(ctx: Context, enabled: Boolean, profile: SchoolProfile = SchoolRegistry.cupk) {
  prefs(ctx).edit().putBoolean("long_login_${profile.id}", enabled).commit()
  if (enabled) {
   setRemembered(ctx, true, profile)
   // 打开长期登录的那一刻，把**已经在 CookieManager 里的会话**立刻改成 400 天持久 cookie。
   // 不补这一步：以前登录过的会话还是「关掉 App 就没」的临时 cookie，下次进来
   // 空教室 / 自动刷新全都报「还没登录教务」——2026-12-26 用户就是勾了长期登录还让它重登。
   runCatching { top.ccbase.campus.school.SchoolCookie.persistSession(profile, days = 400) }
  }
 }
 fun forget(ctx: Context, profile: SchoolProfile = SchoolRegistry.cupk) {
  val edit=prefs(ctx).edit().putBoolean("remember_${profile.id}", false).putBoolean("long_login_${profile.id}", false)
  if(profile.id==SchoolRegistry.cupk.id) edit.remove("remember")
  edit.commit()
  SchoolCookie.clear(profile.host)
  // 门户票据也要删（2026-10-21）：留着它下次进门户还是静默登录，等于"没退出"。
  SchoolCookie.clearPortal()
  WebStorage.getInstance().deleteOrigin(profile.origin)
 }
 /** 用户是否已经就「本机记住登录」做过选择（没选过 = 新装/老版本升级上来）。 */
 fun asked(ctx: Context, profile: SchoolProfile = SchoolRegistry.cupk): Boolean =
  prefs(ctx).getBoolean("asked_${profile.id}", false)
 fun markAsked(ctx: Context, profile: SchoolProfile = SchoolRegistry.cupk) {
  prefs(ctx).edit().putBoolean("asked_${profile.id}", true).commit()
 }
 fun flush() { CookieManager.getInstance().flush() }
}
