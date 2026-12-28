package top.ccbase.campus.school

import android.content.Context
import java.util.Base64
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * 到梦空间（第二课堂，5idream）App 接口客户端（2026-12-28 接入）。
 *
 * 协议（逆向自 App 5.0.0，python 参考实现见 ~/ChenC/projects/5idream/）：
 *   POST https://appdmkj.5idream.net/{path}  form: d=<加密体>
 *   明文 JSON（键排序紧凑，含 signToken）
 *     → AES-CBC/PKCS5(key=随机16位 session_key, iv=ReEncIv) → base64 每60字符插空格 = 段0
 *    session_key → RSA-1024/PKCS#1 v1.5（公钥硬编码）→ base64 = 段1
 *    段0 + "==" + 段1 → 再 base64、每60字符插空格 = d
 *   signToken = MD5( SHA512(紧凑JSON)[1::2][0::2] ).upper()
 *   密码 = DES-ECB(key=51434574, PKCS5) 大写十六进制（32位）
 *
 * 只读：拉「我的」页（积分/诚信/称号/证书/校排名）与我的活动列表。不报名、不签到。
 */
object FiveIdream {

    const val HOST = "https://appdmkj.5idream.net"
    const val VERSION = "5.0.0"
    const val CRED_KEY = "blob_5idream"

    private const val RSA_N_HEX =
        "9eed813259ad13f963176bcab53d04a8d8dd79e85cfa73588dd162cc9b9747d4" +
            "a05d1a8fd11ce7cb38186729bfdd82f6b24141df2b3b021f0d0f9bca4d1120e1" +
            "1554e5fd79dd8373b8025f8bf17a03e463dea876bc4862e8ad19cb38f864ea74" +
            "e4aa53ef15735801dc8fcd3e98e75ef5133d50d8515c5b88d40d3a39b055f6ab"
    private val RSA_N = BigInteger(RSA_N_HEX, 16)
    private val RSA_E = BigInteger.valueOf(65537)
    private const val RSA_BYTES = 128
    private const val AES_IV_RE = "1628092121312213"
    private const val DES_KEY = "51434574"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    class AuthExpired(message: String) : Exception(message)
    class ApiError(val code: String, message: String) : Exception(message)

    data class Account(val label: String, val value: String)
    data class Homepage(
        val name: String?,
        val cardName: String?,
        val schoolRank: String?,
        val practiceNumber: String?,
        val accounts: List<Account>,
    )
    data class Activity(
        val name: String,
        val statusText: String,
        val time: String,
        val category: String,
        val aid: String,
    )
    data class Session(val uid: String, val token: String, val name: String)
    data class OpenActivity(
        val name: String,
        val statusText: String,
        val time: String,
        val category: String,
        val maxScore: String,
        val aid: String,
    )
    data class ActivityDetail(
        val name: String,
        val statusText: String,
        val time: String,
        val address: String,
        val module: String,
        val category: String,
        val joinInfo: String,
        val joinWindow: String,
        val content: String,
        val canJoin: Boolean,
    )

    // ------------------------------------------------------------------ 加密

    private fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    private fun b64(raw: ByteArray): String = Base64.getEncoder().encodeToString(raw)

    /** 标准 base64，每 60 字符插一个空格（对齐 Java b.d）。 */
    private fun b64Spaces(raw: ByteArray): String {
        val s = b64(raw)
        return s.chunked(60).joinToString(" ")
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    /** 键排序、无空格紧凑 JSON，值一律当字符串（对齐 fastjson）。 */
    fun fastJson(params: Map<String, String>): String =
        params.toSortedMap().entries.joinToString(",", "{", "}") { (k, v) ->
            "\"${escape(k)}\":\"${escape(v)}\""
        }

    fun signToken(params: Map<String, String>): String {
        val h = hex(MessageDigest.getInstance("SHA-512").digest(fastJson(params).toByteArray()))
        val odd = h.filterIndexed { i, _ -> i % 2 == 1 }        // h[1::2]
        val even = odd.filterIndexed { i, _ -> i % 2 == 0 }     // odd[0::2]
        return hex(MessageDigest.getInstance("MD5").digest(even.toByteArray())).uppercase()
    }

    fun desPwd(password: String): String {
        val c = Cipher.getInstance("DES/ECB/PKCS5Padding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(DES_KEY.toByteArray(), "DES"))
        return hex(c.doFinal(password.toByteArray(Charsets.UTF_8))).uppercase()
    }

    private fun rsaEncrypt(msg: ByteArray): ByteArray {
        require(msg.size <= RSA_BYTES - 11) { "message too long" }
        val psLen = RSA_BYTES - msg.size - 3
        val rnd = SecureRandom()
        val em = ByteArray(RSA_BYTES)
        em[0] = 0
        em[1] = 2
        for (i in 0 until psLen) {
            var b: Int
            do { b = 1 + rnd.nextInt(255) } while (b == 0)
            em[2 + i] = b.toByte()
        }
        em[2 + psLen] = 0
        System.arraycopy(msg, 0, em, 3 + psLen, msg.size)
        val c = BigInteger(1, em).modPow(RSA_E, RSA_N).toByteArray()
        // 补/裁到固定 128 字节
        return if (c.size == RSA_BYTES) c
        else if (c.size < RSA_BYTES) ByteArray(RSA_BYTES - c.size) + c
        else c.copyOfRange(c.size - RSA_BYTES, c.size)
    }

    private fun aesCbc(key: ByteArray, iv: String, plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv.toByteArray()))
        return c.doFinal(plain)
    }

    fun makeD(params: Map<String, String>): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val rnd = SecureRandom()
        val skey = (1..16).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        val seg0 = b64Spaces(aesCbc(skey.toByteArray(), AES_IV_RE, fastJson(params).toByteArray()))
        val seg1 = b64(rsaEncrypt(skey.toByteArray()))
        val inner = "$seg0==$seg1".toByteArray(Charsets.US_ASCII)
        return b64Spaces(inner)
    }

    // ------------------------------------------------------------------ 设备指纹（standardUA）

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("five_idream", Context.MODE_PRIVATE)

    private fun uaJson(ctx: Context): String {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        var uuid = p.getString("uuid", null)
        var jpush = p.getString("jpush", null)
        var create = p.getLong("create_time", 0L)
        if (uuid == null || jpush == null || create <= 0L) {
            uuid = UUID.randomUUID().toString().replace("-", "")
            jpush = "%013x".format(now and 0xFFFFFFFFFFFFFL)
            create = now - 86_400_000L
            p.edit().putString("uuid", uuid).putString("jpush", jpush).putLong("create_time", create).apply()
        }
        // 与 python _ua_json 同形：sort_keys 紧凑 JSON，时间戳是数字、jPushId 是字符串
        return "{" +
            "\"channelName\":\"yingyongbao\"," +
            "\"countryCode\":\"CN\"," +
            "\"createTime\":$create," +
            "\"device\":\"V2301A\"," +
            "\"hardware\":\"qcom/sm8475\"," +
            "\"jPushId\":\"$jpush\"," +
            "\"modifyTime\":$create," +
            "\"operator\":\"wifi\"," +
            "\"screenResolution\":\"1260*2800\"," +
            "\"startTime\":$create," +
            "\"sysVersion\":\"15\"," +
            "\"system\":\"android\"," +
            "\"uuid\":\"$uuid\"," +
            "\"version\":\"$VERSION\"}"
    }

    // ------------------------------------------------------------------ HTTP

    private suspend fun post(ctx: Context, path: String, params: Map<String, String>): JsonElement? =
        withContext(Dispatchers.IO) {
            val d = makeD(params)
            val body = "d=" + URLEncoder.encode(d, "UTF-8")
            val conn = (URL(HOST + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("standardUA", uaJson(ctx))
                setRequestProperty("User-Agent", "okhttp/3.11.0")
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                if (code !in 200..299) throw ApiError("HTTP$code", "到梦空间返回 HTTP $code")
                val root = json.parseToJsonElement(text).jsonObject
                val c = (root["code"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (c != "100") {
                    val msg = ((root["actionSheet"] as? JsonObject)?.get("content") as? JsonPrimitive)?.contentOrNull
                        ?: (root["msg"] as? JsonPrimitive)?.contentOrNull ?: "请求失败（$c）"
                    if (c == "10005" || c == "10004" || c == "10007") throw AuthExpired(msg)
                    throw ApiError(c, msg)
                }
                root["data"]
            } finally {
                conn.disconnect()
            }
        }

    // ------------------------------------------------------------------ 业务

    suspend fun login(ctx: Context, account: String, password: String): Session {
        val base = linkedMapOf(
            "uid" to "",
            "token" to "",
            "account" to account.trim(),
            "pwd" to desPwd(password),
            "version" to VERSION,
        )
        base["signToken"] = signToken(base)
        val data = post(ctx, "/v2/login/phone", base) as? JsonObject
            ?: throw ApiError("-", "登录返回为空")
        val uid = (data["uid"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val token = (data["token"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (uid.isEmpty() || token.isEmpty()) throw ApiError("-", "登录失败：没拿到 token")
        val name = (data["displayName"] as? JsonPrimitive)?.contentOrNull
            ?: (data["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        prefs(ctx).edit().putString("uid", uid).putString("token", token).putString("name", name).apply()
        return Session(uid, token, name)
    }

    /** 已有会话（不重新登录）。 */
    fun savedSession(ctx: Context): Session? {
        val p = prefs(ctx)
        val uid = p.getString("uid", null).orEmpty()
        val token = p.getString("token", null).orEmpty()
        if (uid.isEmpty() || token.isEmpty()) return null
        return Session(uid, token, p.getString("name", "").orEmpty())
    }

    fun clearSession(ctx: Context) {
        prefs(ctx).edit().remove("uid").remove("token").remove("name").apply()
    }

    suspend fun homepage(ctx: Context, s: Session): Homepage {
        val params = linkedMapOf(
            "uid" to s.uid,
            "token" to s.token,
            "version" to VERSION,
            "page" to "1",
            "timestamp" to System.currentTimeMillis().toString(),
        )
        params["signToken"] = signToken(params)
        return parseHomepage(post(ctx, "/v3/user/mine_homepage", params))
    }

    internal fun parseHomepage(data: JsonElement?): Homepage {
        val d = data as? JsonObject ?: JsonObject(emptyMap())
        val accounts = ArrayList<Account>()
        (d["accountList"] as? JsonArray)?.forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val label = (o["accountTypeSchoolName"] as? JsonPrimitive)?.contentOrNull
                ?: (o["accountTypeName"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val value = (o["accountMoney"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (label.isNotEmpty()) accounts.add(Account(label, value))
        }
        return Homepage(
            name = (d["name"] as? JsonPrimitive)?.contentOrNull,
            cardName = (d["cardName"] as? JsonPrimitive)?.contentOrNull,
            schoolRank = (d["schoolRank"] as? JsonPrimitive)?.contentOrNull,
            practiceNumber = (d["practiceNumber"] as? JsonPrimitive)?.contentOrNull,
            accounts = accounts,
        )
    }

    suspend fun activities(ctx: Context, s: Session, page: Int = 1): List<Activity> {
        val params = linkedMapOf(
            "uid" to s.uid,
            "token" to s.token,
            "version" to VERSION,
            "page" to page.toString(),
            "keyword" to "",
            "type" to "1",
        )
        params["signToken"] = signToken(params)
        return parseActivities(post(ctx, "/v2/activity/mine/list", params))
    }

    internal fun parseActivities(data: JsonElement?): List<Activity> {
        val d = data as? JsonObject ?: return emptyList()
        val list = d["list"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = (o["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            Activity(
                name = name,
                statusText = (o["statusText"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                time = (o["activitytime"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                category = (o["catalog2name"] as? JsonPrimitive)?.contentOrNull
                    ?: (o["activityCatalogName"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                aid = (o["activityId"] as? JsonPrimitive)?.contentOrNull
                    ?: (o["aid"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            )
        }
    }

    /** 可报名活动（App 活动列表第 1 页，客户端筛「报名中」）。 */
    suspend fun openActivities(ctx: Context, s: Session, page: Int = 1): List<OpenActivity> {
        val params = linkedMapOf(
            "uid" to s.uid,
            "token" to s.token,
            "version" to VERSION,
            "page" to page.toString(),
            "timestamp" to System.currentTimeMillis().toString(),
        )
        params["signToken"] = signToken(params)
        val d = post(ctx, "/v2/activity/activities", params)
        val list = (d as? JsonObject)?.get("list") as? JsonArray ?: return emptyList()
        return list.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = (o["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            OpenActivity(
                name = name,
                statusText = (o["statusText"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                time = (o["activitytime"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                category = (o["catalog2name"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                maxScore = (o["maxScore"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                aid = (o["activityId"] as? JsonPrimitive)?.contentOrNull
                    ?: (o["aid"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            )
        }
    }

    /** 活动详情（时间地点、模块/类别、报名人数、报名窗口、简介）。 */
    suspend fun activityDetail(ctx: Context, s: Session, aid: String): ActivityDetail? {
        val params = linkedMapOf(
            "uid" to s.uid,
            "token" to s.token,
            "version" to VERSION,
            "activityId" to aid,
        )
        params["signToken"] = signToken(params)
        val o = post(ctx, "/v2/activity/detail", params) as? JsonObject ?: return null
        fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
        fun fmt(v: String): String {
            // enddate 是 13 位毫秒时间戳（python 实测），startdate 是 "2026.12.29 10:30" 文本
            if (v.length >= 12 && v.all { it.isDigit() }) {
                return runCatching {
                    java.text.SimpleDateFormat("yyyy.MM.dd HH:mm", java.util.Locale.CHINA)
                        .format(java.util.Date(v.toLong()))
                }.getOrDefault(v)
            }
            return v
        }
        val start = fmt(str("startdate").ifBlank { str("begin") })
        val end = fmt(str("enddate").ifBlank { str("end") })
        val time = when {
            start.isNotBlank() && end.isNotBlank() -> "$start ~ $end"
            start.isNotBlank() -> start
            else -> str("activitytime")
        }
        val joinNum = str("joinNum")
        val joinMax = str("joinmaxnum")
        val content = str("content").replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ").trim().take(260)
        return ActivityDetail(
            name = str("activityName"),
            statusText = str("statusText"),
            time = time,
            address = str("address"),
            module = str("catalog1name"),
            category = str("catalog2name"),
            joinInfo = if (joinNum.isNotBlank() || joinMax.isNotBlank()) "已报名 $joinNum/$joinMax" else "",
            joinWindow = str("joindate"),
            content = content,
            canJoin = (o["canJoin"] as? JsonPrimitive)?.contentOrNull == "true",
        )
    }
}
