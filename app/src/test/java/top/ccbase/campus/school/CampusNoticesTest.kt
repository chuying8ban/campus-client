package top.ccbase.campus.school

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 校园通知：官网列表 HTML 解析（夹具照 zcms 真实结构：日期 spans + 标题 h3）。 */
class CampusNoticesTest {

    private val html = """
        <div class="SecondArticle__art--art">
            <div class="SecondArticle__dates">
                <span class="SecondArticle__art--day">2026</span><br/>
                <span class="SecondArticle__art--month">12-11</span>
            </div>
            <a class="SecondArticle__art--link" href="/c/2026-12-11/540400.shtml">
                <h3 class="SecondArticle__art--titles">关于2026年下半年全国大学英语四、六级考试期间封闭教学楼的通知</h3>
                <div class="SecondArticle__art--article"><p></p></div>
            </a>
        </div>
        <hr class="SecondArticle__art--hr" />
        <div class="SecondArticle__art--art">
            <div class="SecondArticle__dates">
                <span class="SecondArticle__art--day">2026</span><br/>
                <span class="SecondArticle__art--month">04-16</span>
            </div>
            <a class="SecondArticle__art--link" href="https://www.cupk.edu.cn/wlxy/c/2026-04-13/533466.shtml">
                <h3 class="SecondArticle__art--titles">“‘一带一路’上的新疆故事”&#32;多语种征文大赛通知</h3>
            </a>
        </div>
    """.trimIndent()

    @Test
    fun `解析官网通知列表_相对链接补全_实体解码`() {
        val items = CampusNotices.parse(html, "https://www.cupk.edu.cn/tzgg/", "学校通知")
        assertEquals(2, items.size)
        val a = items[0]
        assertEquals("2026-12-11", a.date)
        assertEquals("关于2026年下半年全国大学英语四、六级考试期间封闭教学楼的通知", a.title)
        assertEquals("https://www.cupk.edu.cn/c/2026-12-11/540400.shtml", a.url)
        assertEquals("学校通知", a.source)
        val b = items[1]
        assertTrue("绝对链接不动", b.url.startsWith("https://www.cupk.edu.cn/wlxy/"))
        assertTrue("&#32; 要解成空格", b.title.contains(" "))
        assertEquals("2026-04-16", b.date)
    }

    @Test
    fun `教务部来源也走同一个解析`() {
        val items = CampusNotices.parse(html, "https://www.cupk.edu.cn/jwb/tzgg/", "教务部")
        assertEquals(2, items.size)
        assertEquals("教务部", items[0].source)
    }

    @Test
    fun `来源清单是学校通知加教务部各栏目`() {
        val ids = CampusNotices.SOURCES.map { it.id }
        assertEquals("school", ids.first())
        assertEquals("jwb", ids[1])
        assertTrue("教务部子栏目也要有", ids.size >= 4)
    }

    @Test
    fun `教务部 middleNotice 列表模板也能解析`() {
        val h = """
            <li class="middleNotice__notice--list">
              <a href="/jwb/c/2026-12-21/540564.shtml" title="关于2026年教务部职员晋升名单的公示">关于2026年教务部职员晋升名单的公示</a>
              <span class="middleNotice--dates">2026-12-21</span>
            </li>
        """.trimIndent()
        val items = CampusNotices.parse(h, "https://www.cupk.edu.cn/jwb/tzgg/", "教务部")
        assertEquals(1, items.size)
        assertEquals("关于2026年教务部职员晋升名单的公示", items[0].title)
        assertEquals("2026-12-21", items[0].date)
        assertEquals("https://www.cupk.edu.cn/jwb/c/2026-12-21/540564.shtml", items[0].url)
    }
}
