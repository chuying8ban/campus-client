package top.ccbase.campus.school

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 「记住账号密码」——**可选**，默认关闭。
 *
 * 为什么需要它：现有的"自动登录"只是**保住会话**（把学校发的 Session Cookie 改写成持久 Cookie），
 * 学校那边一旦让会话过期（树维 EAMS 的 SESSION 通常几小时就到期），客户端没有任何办法凭空续上，
 * 只能重新登录。用户要的是"再也不用输密码"，那就必须本机留一份凭据。
 *
 * 边界：
 *  · 密钥在 Android Keystore 里（硬件支持时不出安全芯片），本文件只存密文；
 *  · 只在**学校的登录页**里自动填 + 自动提交，不做别的自动化；
 *  · 用户随时可以在导入页关掉，一关就连密文一起删；
 *  · 卸载 / 清除数据即消失，不上传、不参与云同步。
 */
object CredentialVault {

    private const val PREFS = "school_cred"
    /** 旧版单一槽位（只存过一份）。只作为迁移来源，不再直接写。 */
    private const val K_LEGACY = "blob"
    private const val KEY_ALIAS = "campus_school_cred"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    /**
     * 凭据**按系统分槽**（2026-11-02 用户：「这俩密码不一样，你要分清楚」）。
     *
     * 融合门户（CAS `cas.cupk.edu.cn`）与教务系统（`eams.cupk.edu.cn`）是**两套独立口令**，
     * 而以前只有一个 `blob` 槽：在哪个页面勾的「记住密码」都会把那一份填到**两个**登录页上 ——
     * 结果门户登录页被填进了教务密码，一点登录就报错，用户还得每次手动清掉重输。
     *
     * 现在各存各的、各填各的；**门户页永远不会用到教务那份**（哪怕它存在）。
     */
    enum class Realm(val key: String, val title: String) {
        /** 融合门户统一身份认证（主入口） */
        PORTAL("blob_portal", "融合门户"),
        /** 教务系统直登（备用入口） */
        EAMS("blob_eams", "教务系统"),
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 旧版那一份只可能来自教务侧（那时主入口还是直登），迁移到 EAMS 槽；绝不给 PORTAL 用。 */
    private fun migrateLegacy(ctx: Context) {
        val p = prefs(ctx)
        if (p.getString(K_LEGACY, null) == null) return
        if (p.getString(Realm.EAMS.key, null) == null) {
            p.edit().putString(Realm.EAMS.key, p.getString(K_LEGACY, null)).commit()
        }
        p.edit().remove(K_LEGACY).commit()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    /** 存一份到指定系统（覆盖同槽旧的）。失败返回 false —— 调用方要告诉用户"没存上"。 */
    fun save(ctx: Context, realm: Realm, user: String, pass: String): Boolean = runCatching {
        migrateLegacy(ctx)
        saveNamed(ctx, realm.key, user, pass)
    }.getOrDefault(false)

    /** 存一份到指定 key（到梦空间这种不在 Realm 枚举里的第三方账号用它，别污染学校那两个槽）。 */
    fun saveNamed(ctx: Context, key: String, user: String, pass: String): Boolean = runCatching {
        if (user.isBlank() || pass.isEmpty()) return false
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ct = cipher.doFinal("$user\n$pass".toByteArray(Charsets.UTF_8))
        val blob = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(ct, Base64.NO_WRAP)
        prefs(ctx).edit().putString(key, blob).commit()
    }.getOrDefault(false)

    /** 只读指定系统那一份；另一个系统的凭据**永远不会**从这里漏出来。 */
    fun load(ctx: Context, realm: Realm): Pair<String, String>? = runCatching {
        migrateLegacy(ctx)
        loadNamed(ctx, realm.key)
    }.getOrNull()

    fun loadNamed(ctx: Context, key: String): Pair<String, String>? = runCatching {
        val blob = prefs(ctx).getString(key, null) ?: return null
        val (ivB64, ctB64) = blob.split(":", limit = 2).takeIf { it.size == 2 } ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, key(),
            GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)),
        )
        val plain = String(cipher.doFinal(Base64.decode(ctB64, Base64.NO_WRAP)), Charsets.UTF_8)
        val nl = plain.indexOf('\n')
        if (nl <= 0) return null
        plain.substring(0, nl) to plain.substring(nl + 1)
    }.getOrNull()

    fun has(ctx: Context, realm: Realm): Boolean {
        migrateLegacy(ctx)
        return prefs(ctx).getString(realm.key, null) != null
    }

    fun hasAny(ctx: Context): Boolean = Realm.entries.any { has(ctx, it) }

    fun clear(ctx: Context, realm: Realm) {
        prefs(ctx).edit().remove(realm.key).commit()
    }

    /** 全清（关掉「记住账号密码」开关时用）。 */
    fun clearAll(ctx: Context) {
        prefs(ctx).edit().remove(Realm.PORTAL.key).remove(Realm.EAMS.key).remove(K_LEGACY).commit()
    }

    /**
     * 在教务登录页里自动填 + 自动提交。
     *
     * 用 placeholder 找输入框（树维 authc 的 Vue 页面没有稳定的 id），并且用
     * `HTMLInputElement.prototype` 的原生 setter 写值 —— 直接 `el.value = x` 不会触发 Vue 的
     * 双向绑定，点登录时提交的仍然是空串（这是这类自动填充最常见的坑）。
     */
    /**
     * 统一身份认证（CAS）登录页的自动填充（2026-10-19 融合门户改造）。
     *
     * 与教务直登的区别只有两点，但都很要紧：
     *  ① CAS 页有**稳定 id**（`#username` / `#password`），不用按 placeholder 猜；
     *  ② CAS **强制验证码**（`enableCaptcha=Y`）—— 所以**绝不自动提交**，
     *    填完就把光标送进验证码框。自动点「登录」只会被驳回，还会白攒失败次数。
     *
     * `pass = null` = **只填学号、不碰密码框**（2026-11-02）：门户口令与教务口令是两套，
     * 没单独存过门户那份时宁可空着让用户自己输，也绝不拿教务密码顶上 —— 填错的密码
     * 会让用户以为"App 记错了"，还得先清掉再重输。
     */
    fun ssoAutofillJs(user: String, pass: String? = null): String {
        fun esc(s: String) = s.replace("\\", "\\\\").replace("'", "\\'")
            .replace("\n", "\\n").replace("\r", "\\r")
        val pLiteral = if (pass == null) "null" else "'${esc(pass)}'"
        return """
        (function(){
          try {
            var U = '${esc(user)}', P = $pLiteral;
            var u = document.getElementById('username') || document.querySelector('input[name=username]');
            var p = document.getElementById('password') || document.querySelector('input[name=password]');
            if (!u || !p) return 'noform';
            var set = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;
            set.call(u, U); u.dispatchEvent(new Event('input',{bubbles:true}));
            u.dispatchEvent(new Event('change',{bubbles:true}));
            if (P === null) {
              // 只填学号：**一个字都不写密码框**。
              // 以前这里会 set.call(p,'') 清空，但重试会打在第 600/1800/4200ms，
              // 用户中途手输的密码会被自己抹掉。门户密码只由用户输入。
              p.focus();
              return 'filled-user-only';
            }
            set.call(p, P); p.dispatchEvent(new Event('input',{bubbles:true}));
            p.dispatchEvent(new Event('change',{bubbles:true}));
            var c = document.getElementById('captcha');
            if (c) { c.focus(); return 'filled-need-captcha'; }
            // 没验证码框（学校偶尔关掉）才允许提交
            var btns = Array.prototype.slice.call(document.querySelectorAll('button,input[type=submit]'));
            var b = btns.filter(function(e){ return /登\s*录|login/i.test(e.innerText||e.value||''); })[0];
            if (b) { b.click(); return 'clicked'; }
            return 'filled';
          } catch (e) { return 'err:' + e.message; }
        })()
        """.trimIndent()
    }

    /**
     * 验证码填够位数就**自动提交**（2026-10-21 用户原话：
     * 「我点了登录完成才自动给我登进去，我希望它不需要我自己点就能自动登录」）。
     *
     * 为什么要靠"点它的登录按钮"而不是 `form.submit()`：CAS 的提交前会
     * `encrypt()`（RSA 加密密码）+ 写 `_eventId`，直接 submit 会漏掉这两步、登录必然失败。
     * 所以这里只做"替用户按一下按钮"，页面的校验逻辑一行不碰。
     *
     * 触发条件写得保守：验证码 ≥4 位、账号密码都非空、每次页面加载只提交一次。
     * 提交失败（验证码错）页面会重新加载，重新加载后计数清零 —— 不会无限循环提交。
     */
    /**
     * 验证码填够就让页面自己提交登录（用户 2026-10-21：「我希望它不需要我自己点就能自动登录」）。
     *
     * 为什么是**轮询**而不是挂一次监听（上一版就是监听，用户截图里验证码框还空着、页面毫无反应）：
     * CAS 的表单是异步渲染的，注入时机稍早一点 `#captcha` 就还不存在，脚本直接 `return 'nocaptcha'`
     * 走人 —— 之后再怎么输入都没人管。改成每 400ms 找一次，DOM 什么时候出来都能接上，
     * 节点被 Vue 换掉也不怕（每轮重新查）。
     *
     * 提交方式必须是**点它自己的登录按钮**：CAS 的点击处理器里有 `encrypt()`（RSA 加密密码）和
     * `_eventId`，直接 `form.submit()` 必然登录失败。
     */
    fun ssoCaptchaAutoSubmitJs(): String = """
        (function(){
          try{
            if (window.__campusWatcher) return 'already';
            window.__campusWatcher = true;
            var fired = false;
            function pick(){
              var c = document.getElementById('captcha');
              if (!c){
                var ins = document.querySelectorAll('input');
                for (var i=0;i<ins.length;i++){
                  var ph = ins[i].placeholder || '';
                  if (ph.indexOf('验证码') >= 0) { c = ins[i]; break; }
                }
              }
              return c;
            }
            function go(){
              if (fired) return;
              var c = pick(); if (!c) return;
              var u = document.getElementById('username'), p = document.getElementById('password');
              if (!u || !p) return;
              if (!(u.value||'').trim() || !(p.value||'')) return;
              if ((c.value||'').trim().length < 4) return;
              fired = true;
              var b = document.querySelector('.userButton') || document.getElementById('accountLogin');
              if (b) { b.click(); return; }
              var f = document.getElementById('fm1');
              if (f) f.submit();
            }
            // 点了「企业微信」：页面脚本会写 loginWay=CORP_WECHAT，之后整页的 ready 回调
            // 都在 init()→WwLogin() 抛异常（企微 SDK 被混合内容挡了），登录按钮从此点不动。
            // 看见这个 cookie 就清回账号登录并重载一次（最多两次，绝不循环）。
            function dropWechatTab(){
              try{
                if (document.cookie.indexOf('loginWay=CORP_WECHAT') < 0) return false;
                document.cookie = 'loginWay=username; path=/';
                var n = parseInt(window.sessionStorage.getItem('campusLoginWayGuard') || '0', 10) + 1;
                window.sessionStorage.setItem('campusLoginWayGuard', String(n));
                if (n <= 2) location.reload();
                return true;
              }catch(e){ return false; }
            }
            // 10 分钟封顶：够人慢吞吞输验证码，也不至于在页面上挂一个永不退出的定时器
            var ticks = 0;
            var t = setInterval(function(){
              ticks++;
              if (fired || ticks > 1500) { clearInterval(t); return; }
              if (dropWechatTab()) return;
              go();
            }, 400);
            return 'watching';
          }catch(e){ return 'err:' + e.message; }
        })()
    """.trimIndent()

    /**
     * 统一身份认证页的**版式**修正（只碰 CSS，不碰任何输入内容和提交逻辑）。
     *
     * 学校这套模板在小屏上把页脚 `.footer` 固定到了底部（`position:fixed;bottom:0`，深灰半透明），
     * 结果它正好压住「登录」按钮 —— 用户截图里那条盖着 ICP备案 的黑带就是它，手指点下去点的是页脚。
     * 桌面浏览器上不明显，手机上必现。这里把页脚放回正常流，按钮就露出来了。
     */
    fun ssoLayoutFixJs(): String = """
        (function(){
          try{
            if (window.__campusFooterFix) return 'already';
            window.__campusFooterFix = true;
            var s = document.createElement('style');
            s.id = 'campus-sso-layout';
            s.textContent = '.footer{position:static!important;bottom:auto!important;left:auto!important;' +
              'background:transparent!important;margin-top:18px!important;height:auto!important;}' +
              '.footer p{color:#8a8a8a!important;opacity:1!important;line-height:1.6!important;height:auto!important;}' +
              'body{padding-bottom:12px!important;}';
            (document.head || document.documentElement).appendChild(s);
            return 'ok';
          }catch(e){ return 'err:' + e.message; }
        })()
    """.trimIndent()

    /**
     * 自动填写验证码：用原生 setter 写 `#captcha` 再派发 input/change。
     *
     * 只填框、不提交 —— 提交仍然交给 [ssoCaptchaAutoSubmitJs] 的轮询点击
     * （页面自己的点击处理器里有 RSA 加密与 `_eventId`，绕过去必然登录失败）。
     */
    fun ssoCaptchaFillJs(code: String): String {
        val safe = code.filter { it.isLetterOrDigit() }.take(8)
        return """
        (function(){
          try{
            var c = document.getElementById('captcha');
            if (!c) return 'nocaptcha';
            var set = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;
            set.call(c, '$safe');
            c.dispatchEvent(new Event('input',{bubbles:true}));
            c.dispatchEvent(new Event('change',{bubbles:true}));
            return 'filled';
          }catch(e){ return 'err:' + e.message; }
        })()
        """.trimIndent()
    }

    /**
     * 清掉被「企业微信」标签写坏的登录方式 cookie。
     *
     * 点一次企业微信，页面脚本会写 `loginWay=CORP_WECHAT`，之后每次加载都在
     * `changeLoginWay → init() → WwLogin()` 抛异常（企微 SDK 是 http 外部脚本，
     * 这里被混合内容策略挡了），把后面绑定登录按钮/回车/验证码回填的整段 ready
     * 回调一起掐掉 —— 表现是「登录页能看能填，点登录没反应」。清回账号登录并
     * 重载一次即可复原；用 sessionStorage 打底，绝不反复刷新。
     */
    fun ssoLoginWayResetJs(): String = """
        (function(){
          try{
            if (/(^|;\s*)loginWay=CORP_WECHAT/i.test(document.cookie)) {
              document.cookie = 'loginWay=username; path=/';
              if (!window.sessionStorage.getItem('campusLoginWayReset')) {
                window.sessionStorage.setItem('campusLoginWayReset','1');
                location.reload();
                return 'reloading';
              }
              return 'reset';
            }
            if (window.sessionStorage.getItem('campusLoginWayReset')) {
              window.sessionStorage.removeItem('campusLoginWayReset');
            }
            return 'ok';
          }catch(e){ return 'err:' + e.message; }
        })()
    """.trimIndent()

    fun autofillJs(user: String, pass: String): String {
        fun esc(s: String) = s.replace("\\", "\\\\").replace("'", "\\'")
            .replace("\n", "\\n").replace("\r", "\\r")
        return """
        (function(){
          try {
            var U = '${esc(user)}', P = '${esc(pass)}';
            var ins = Array.prototype.slice.call(document.querySelectorAll('input'));
            var u = ins.filter(function(i){ return /用户名|账号|学号/.test(i.placeholder||''); })[0];
            var p = ins.filter(function(i){ return /密码/.test(i.placeholder||'') || i.type==='password'; })[0];
            if (!u || !p) return 'noform';
            var set = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;
            set.call(u, U); u.dispatchEvent(new Event('input',{bubbles:true}));
            set.call(p, P); p.dispatchEvent(new Event('input',{bubbles:true}));
            var btns = Array.prototype.slice.call(document.querySelectorAll('button,.el-button,.sw-button,input[type=submit]'));
            var b = btns.filter(function(e){ return /^\s*登\s*录\s*$/.test(e.innerText||e.value||''); })[0];
            if (!b) return 'filled';
            b.click();
            return 'clicked';
          } catch (e) { return 'err:' + e.message; }
        })()
        """.trimIndent()
    }
}
