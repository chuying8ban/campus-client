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
        Source("jwb_xjgl", "学籍管理", "https://www.cupk.edu.cn/jwb/xjgl/tzgg/"),
        Source("jwb_jxyx", "教学运行", "https://www.cupk.edu.cn/jwb/jxyx/tzgg/"),
        Source("jwb_sjjx", "实践教学", "https://www.cupk.edu.cn/jwb/sjjx/tzgg/"),
        // 2026-12-28 用户：学院官网也有不少通知（例：数理与人工智能学院 12-28 天梯赛通知）
        Source("szxy", "数理与人工智能", "https://www.cupk.edu.cn/szxy/tzgg/"),
        Source("gxy", "工学院", "https://www.cupk.edu.cn/gxy/tzgg/"),
        Source("wlxy", "文理学院", "https://www.cupk.edu.cn/wlxy/tzgg/"),
    )

    /** 每页 10 条；默认翻 3 页（约 30 条/来源）。 */
    const val PAGES_PER_SOURCE = 3

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131 Mobile Safari/537.36"

    private val itemRe = Regex(
        """<span class="SecondArticle__art--day">(\d{4})</span>[\s\S]{0,200}?<span class="SecondArticle__art--month">([^<]+)</span>[\s\S]{0,400}?<a class="SecondArticle__art--link" href="([^"]+)"[\s\S]{0,200}?<h3[^>]*>([\s\S]*?)</h3>"""
    )

    /** 学院站那套列表模板（middleArticle，跟 SecondArticle 字段名一样、类名前缀不同） */
    private val itemRe3 = Regex(
        """<span class="middleArticle__art--day">(\d{4})</span>[\s\S]{0,200}?<span class="middleArticle__art--month">([^<]+)</span>[\s\S]{0,400}?<a class="middleArticle__art--link" href="([^"]+)"[\s\S]{0,200}?<h3[^>]*>([\s\S]*?)</h3>"""
    )

    /** 教务部那套列表模板（middleNotice）：`<li class="middleNotice__notice--list"><a href title>…</a><span class="middleNotice--dates">日期</span>` */
    private val itemRe2 = Regex(
        """<a href="([^"]+)"[^>]*title="([^"]+)"[^>]*>([^<]*)</a>\s*<span class="middleNotice--dates">([^<]+)</span>"""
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
        val out = ArrayList<NoticeItem>()
        itemRe.findAll(html).forEach { m ->
            val year = m.groupValues[1].trim()
            val md = m.groupValues[2].trim()
            val href = m.groupValues[3].trim()
            val title = unescape(m.groupValues[4].replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim()
            if (title.isNotEmpty() && href.isNotEmpty()) {
                val url = if (href.startsWith("http")) href else root + (if (href.startsWith("/")) href else "/$href")
                out.add(NoticeItem(title, "$year-$md", url, source))
            }
        }
        if (out.isEmpty()) {
            itemRe3.findAll(html).forEach { m ->
                val year = m.groupValues[1].trim()
                val md = m.groupValues[2].trim()
                val href = m.groupValues[3].trim()
                val title = unescape(m.groupValues[4].replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim()
                if (title.isNotEmpty() && href.isNotEmpty()) {
                    val url = if (href.startsWith("http")) href else root + (if (href.startsWith("/")) href else "/$href")
                    out.add(NoticeItem(title, "$year-$md", url, source))
                }
            }
        }
        if (out.isEmpty()) {
            itemRe2.findAll(html).forEach { m ->
                val href = m.groupValues[1].trim()
                val title = unescape(m.groupValues[2]).replace(Regex("\\s+"), " ").trim()
                val date = m.groupValues[4].trim()
                if (title.isNotEmpty() && href.isNotEmpty()) {
                    val url = if (href.startsWith("http")) href else root + (if (href.startsWith("/")) href else "/$href")
                    out.add(NoticeItem(title, date, url, source))
                }
            }
        }
        return out
    }

    private fun get(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "text/html")
        }
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("官网返回 HTTP ${conn.responseCode}")
            return conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
    }

    /** 一个来源翻 [pages] 页（第 1 页是目录本身，之后 index_2.shtml / index_3.shtml …），按链接去重。 */
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<NoticeItem>>>()

    suspend fun fetch(src: Source, pages: Int = PAGES_PER_SOURCE): List<NoticeItem> = withContext(Dispatchers.IO) {
        // 3.5.16：5 分钟内存缓存，切来切去不再每次重抓 3 页
        cache[src.id]?.let { (at, list) ->
            if (System.currentTimeMillis() - at < 5 * 60_000L) return@withContext list
        }
        val all = LinkedHashMap<String, NoticeItem>()
        var lastErr: Exception? = null
        for (p in 1..pages.coerceAtLeast(1)) {
            val url = if (p == 1) src.url else src.url.trimEnd('/') + "/index_$p.shtml"
            try {
                parse(get(url), src.url, src.name).forEach { all.putIfAbsent(it.url, it) }
            } catch (e: Exception) {
                lastErr = e
                if (p == 1) throw e else break   // 首页失败算失败；后面页失败就先返回已有的
            }
        }
        if (all.isEmpty() && lastErr != null) throw lastErr
        val list = all.values.toList()
        cache[src.id] = System.currentTimeMillis() to list
        list
    }

    /** 通知正文（点开在 App 里看）：静态页 `c-right-detail__content` 块，失败返回 null（界面退回浏览器打开）。 */
    suspend fun fetchDetail(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val html = get(url)
            val i = html.indexOf("c-right-detail__content")
            if (i < 0) return@runCatching null
            var block = html.substring(i, minOf(html.length, i + 30_000))
            block = block.replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
            var text = unescape(block.replace(Regex("<[^>]+>"), " "))
            text = text.replace(Regex("[ \\t\\u00a0]+"), " ")
                .replace(Regex("\\n\\s*\\n+"), "\n").trim()
            // 砍掉尾部"分享到…/版权"部分
            listOf("分享到", "版权所有").forEach { mark ->
                val k = text.indexOf(mark)
                if (k > 200) text = text.substring(0, k).trim()
            }
            text.takeIf { it.length > 20 }
        }.getOrNull()
    }
}
