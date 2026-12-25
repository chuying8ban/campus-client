package top.ccbase.campus.school

import android.webkit.CookieManager
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 空教室查询 —— 教务「综合服务 → 空教室查询」那条接口（`/student/ws/room-borrow/free-list`）。
 *
 * 只读：不借教室、不预约，只问「这个教学周的这一天的这几节课，哪些教室空着」。
 * 会话就是内置浏览器里登录教务留下的 Cookie（`SESSION` / `__pstsid__`，挂在 `/student`），
 * 直接读 CookieManager，不经服务器、也不碰密码。
 *
 * 2026-12-25 实测（用真账号 curl 过）：
 *   - `campusId` 只有 1 = 克拉玛依校区；
 *   - 节次 1~12：上午 1-5、下午 6-9、晚上 10-12（`get-unit-campus` 返回的 dayPart 就按这个分）；
 *   - 传 `weeks`+`weekdays`+`units` = **整段都空**的教室（units 传 1..12 = 全天没课）。
 */
data class FreeRoom(
    val name: String,
    val building: String,
    val roomType: String,
    val seats: Int?,
    val floor: Int?,
)

object RoomFree {
    const val CAMPUS_ID = 1
    private const val HOST = "https://eams.cupk.edu.cn"
    private const val PATH = "/student/ws/room-borrow/free-list"

    val MORNING: List<String> = (1..5).map { it.toString() }
    val AFTERNOON: List<String> = (6..9).map { it.toString() }
    val EVENING: List<String> = (10..12).map { it.toString() }
    val ALL: List<String> = (1..12).map { it.toString() }

    /** 还没登录教务（或会话过期）——界面该说的是「先更新一次课表把登录做掉」。 */
    class NoSession : Exception("还没有登录教务：先到「课表 → 更新课表」登录一次")

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** 把教务会话 Cookie 拼成一条 Cookie 头（`/student` 与 `/` 两条都读，取非空值）。 */
    internal fun cookieHeader(cm: CookieManager? = CookieManager.getInstance()): String {
        if (cm == null) return ""
        val map = LinkedHashMap<String, String>()
        for (path in listOf("/student", "/student/", "/")) {
            val header = cm.getCookie("$HOST$path").orEmpty()
            header.split(";").forEach { part ->
                val p = part.trim()
                val eq = p.indexOf('=')
                if (eq > 0) {
                    val n = p.substring(0, eq).trim()
                    val v = p.substring(eq + 1).trim()
                    if (n.isNotEmpty() && v.isNotEmpty()) map[n] = v
                }
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    internal fun bodyJson(week: Int, weekday: Int, units: List<String>, buildingId: String = ""): String {
        fun arr(xs: List<String>) = xs.joinToString(",", "[", "]") { JsonPrimitive(it).toString() }
        return "{" +
            "\"buildingId\":${JsonPrimitive(buildingId)}," +
            "\"campusId\":$CAMPUS_ID," +
            "\"roomId\":\"\"," +
            "\"dateTimeSegmentCmd\":{\"weeks\":${arr(listOf(week.toString()))}," +
            "\"weekdays\":${arr(listOf(weekday.toString()))}," +
            "\"units\":${arr(units)}}," +
            "\"seatsForLessonGte\":\"\"," +
            "\"hasDataPermission\":false}"
    }

    /** 解析 free-list 的响应。空/坏 → 空表（界面显示「没查到」，不抛）。 */
    internal fun parse(raw: String?): List<FreeRoom> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val list = root["roomList"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = (o["nameZh"] as? JsonPrimitive)?.content?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val b = (o["building"] as? JsonObject)
            val t = (o["roomType"] as? JsonObject)
            FreeRoom(
                name = name,
                building = (b?.get("nameZh") as? JsonPrimitive)?.content?.trim().orEmpty(),
                roomType = (t?.get("nameZh") as? JsonPrimitive)?.content?.trim().orEmpty(),
                seats = (o["seatsForLesson"] as? JsonPrimitive)?.intOrNull,
                floor = (o["floor"] as? JsonPrimitive)?.intOrNull,
            )
        }
    }

    /**
     * 查一段时间的空教室。阻塞调用，别在主线程跑（界面层用 Dispatchers.IO 包）。
     * 会话没了（教务 302 跳登录）抛 [NoSession]。
     */
    suspend fun fetch(week: Int, weekday: Int, units: List<String>, buildingId: String = ""): List<FreeRoom> =
        withContext(Dispatchers.IO) {
            val cookie = cookieHeader()
            if (cookie.isBlank()) throw NoSession()
            val c = (URL(HOST + PATH).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cookie", cookie)
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131 Mobile Safari/537.36",
                )
            }
            try {
                c.outputStream.use { it.write(bodyJson(week, weekday, units, buildingId).toByteArray(Charsets.UTF_8)) }
                val code = c.responseCode
                if (code in 300..399) throw NoSession()
                if (code !in 200..299) throw IllegalStateException("教务返回 HTTP $code")
                val text = c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                parse(text)
            } finally {
                c.disconnect()
            }
        }
}
