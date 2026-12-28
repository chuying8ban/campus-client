package top.ccbase.campus.school

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 校园通知（2026-12-28）：学校官网「通知公告」与教务部「通知公告」的公开列表。
 * 页面是 zcms 服务端渲染的静态 HTML（每页 10 条，`index_2.shtml` 翻页），不用登录、不碰账号。
 * 只拉列表（日期 + 标题 + 链接），点开原文走 Custom Tabs（Links.open）。
 */
data class NoticeItem(
    val title: String,
    val date: String,
    val url: String,
    val source: String,
)

object CampusNotices {

    data class Source(val id: String, val name: String, val url: String)

    val SOURCES = listOf(
        Source("school", "学校通知", "https://www.cupk.edu.cn/tzgg/"),
        Source("jwb", "教务部", "https://www.cupk.edu.cn/jwb/tzgg/"),
    )

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131 Mobile Safari/537.36"

    private val itemRe = Regex(
        """<span class="SecondArticle__art--day">(\d{4})</span>[\s\S]{0,200}?<span class="SecondArticle__art--month">([^<]+)</span>[\s\S]{0,400}?<a class="SecondArticle__art--link" href="([^"]+)"[\s\S]{0,200}?<h3[^>]*>([\s\S]*?)</h3>"""
    )

    private fun unescape(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&#32;", " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    /** 解析列表页 HTML。相对链接按站点根解析（官网列表里两种写法都有）。 */
    fun parse(html: String, baseUrl: String, source: String): List<NoticeItem> {
        val root = runCatching {
            val u = URL(baseUrl)
            "${u.protocol}://${u.host}"
        }.getOrNull().orEmpty()
        return itemRe.findAll(html).mapNotNull { m ->
            val year = m.groupValues[1].trim()
            val md = m.groupValues[2].trim()
            val href = m.groupValues[3].trim()
            val title = unescape(m.groupValues[4].replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim()
            if (title.isEmpty() || href.isEmpty()) return@mapNotNull null
            val url = if (href.startsWith("http")) href else root + (if (href.startsWith("/")) href else "/$href")
            NoticeItem(title, "$year-$md", url, source)
        }.toList()
    }

    suspend fun fetch(src: Source): List<NoticeItem> = withContext(Dispatchers.IO) {
        val conn = (URL(src.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "text/html")
        }
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("官网返回 HTTP ${conn.responseCode}")
            val html = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            parse(html, src.url, src.name)
        } finally {
            conn.disconnect()
        }
    }
}
