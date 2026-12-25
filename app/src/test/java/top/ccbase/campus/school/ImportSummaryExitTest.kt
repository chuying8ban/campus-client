package top.ccbase.campus.school

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import top.ccbase.campus.CampusApplication
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.data.remote.TokenStore
import top.ccbase.campus.net.ApiUser
import top.ccbase.campus.net.CampusApi
import top.ccbase.campus.ui.me.CrawlScreen
import top.ccbase.campus.ui.theme.CampusTheme

/**
 * 「导完了点完成要能退回去」的整页验收（2026-12-20 用户报：重新登录教务后，
 * 在「已导入本机」这页点完成没有自动退回）。
 *
 * 走的是**粘贴导入**这条能脱离 WebView 的路径 —— 它和教务导入共用同一个 Summary 页
 * 与同一套收尾状态机，所以能在这里复现真机上的收尾行为。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xhdpi")
class ImportSummaryExitTest {

    @get:Rule
    val rule = createComposeRule()

    private fun app() = ApplicationProvider.getApplicationContext<CampusApplication>()

    private lateinit var db: CampusDb
    private var closed = 0

    private val pasted =
        "高等数学A(1)\t张三\t逸夫楼201\t周一 第1-2节 1-16周\n" +
            "大学英语\t王五\t文成楼125\t周三 第3-4节 2-16周"

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app(), CampusDb::class.java).allowMainThreadQueries().build()
        TokenStore.clear(app())
        closed = 0
    }

    @After
    fun tearDown() {
        db.close()
        TokenStore.clear(app())
    }

    private fun openSummary() {
        rule.setContent {
            CampusTheme {
                CrawlScreen(db = db, api = CampusApi(), onClose = { closed++ })
            }
        }
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("教务页打不开？粘贴课表导入", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("教务页打不开？粘贴课表导入", substring = true).performClick()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("课表内容 / 网页源码").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("课表内容 / 网页源码").performTextInput(pasted)
        rule.waitForIdle()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("导入这", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("导入这", substring = true).performClick()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("已导入本机").fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
    }

    /** 点「完成」必须给出下一步可点的东西（要么直接退出，要么弹确认框），不能没反应。 */
    @Test
    fun `没有云端账号时点完成会有出口而不是卡死`() {
        openSummary()
        rule.onNodeWithText("完成").performClick()
        rule.waitForIdle()
        val dialog = rule.onAllNodesWithText("还没同步到云端").fetchSemanticsNodes().size
        val exited = closed
        assertTrue(
            "点完成后既没弹确认框也没退出 —— 用户看到的就是「点了没反应」",
            dialog > 0 || exited > 0,
        )
        if (dialog > 0) {
            rule.onNodeWithText("不同步，仅本机用").performClick()
            rule.waitForIdle()
        }
        assertEquals("选「不同步」必须真的退出这一页", 1, closed)
    }

    /**
     * 云端账号过期 → 同步必然失败。此时：
     * ① 必须给出「新建访客账号 / 只在本机」的明确出路，而不是永远失败的死循环；
     * ② 点「完成」必须真的退回去（用户 2026-12-20 报的就是这一步退不回去）。
     */
    @Test
    fun `云端账号过期同步失败后仍然点完成能退回去`() {
        // 造一个已过期的旧访客令牌：obtainToken 会直接短路成失败，不走网络
        TokenStore.save(
            app(), "expired-token", LocalDateTime.now().minusDays(1).toString(),
            ApiUser(uid = 999, student_id = "guest-999", name = "访客"),
        )
        openSummary()

        rule.onNodeWithText("同意并同步到云端", substring = true).performClick()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("同意并同步").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("同意并同步").performClick()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("云端同步没完成", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
        assertEquals("同步失败不该把人自动送走（不能把未上传说成已同步）", 0, closed)

        // 过期身份必须有出路：确认新建访客，或明说只在本机
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("云端账号已过期").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("只在本机，不同步").performClick()
        rule.waitForIdle()
        assertEquals("还没选完就退出了？", 0, closed)

        // 现在点「完成」：必须能走掉
        rule.onNodeWithText("完成").performClick()
        rule.waitForIdle()
        if (rule.onAllNodesWithText("还没同步到云端").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText("不同步，仅本机用").performClick()
            rule.waitForIdle()
        }
        assertEquals("同步失败后再点完成仍然退不回去", 1, closed)
    }
}