package top.ccbase.campus.ui.schedule

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.data.local.Course
import top.ccbase.campus.data.local.Meta
import top.ccbase.campus.data.local.Slot
import top.ccbase.campus.ui.theme.CampusTheme

/**
 * 课表页必须**跟着库变**，不能只在进页面时读一次。
 *
 * 为什么钉这一条（2026-12-20）：导入课表的页面是盖在课表页**上面**的覆盖层，
 * 底下的课表页不会重新组合 —— 以前是一次性读取，导完点「完成」退回来看到的还是旧课表，
 * 用户会以为"导入没生效"，必须切到别的 tab 再切回来才刷新。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class ScheduleLiveRefreshTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var db: CampusDb

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CampusDb::class.java,
        ).allowMainThreadQueries().build()
        runBlocking {
            db.dao().metaPut(Meta("semester_start", "2026-08-31"))
            db.dao().metaPut(Meta("term_weeks", "18"))
        }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `导入写库后课表页自己刷新_不用切走再切回`() {
        rule.setContent { CampusTheme { ScheduleScreen(db = db) } }
        rule.waitForIdle()
        // 先确认页面真的进到了渲染完成的状态
        runCatching {
            rule.waitUntil(10_000) {
                rule.onAllNodesWithText("", substring = true).fetchSemanticsNodes().size > 3
            }
        }

        // 模拟"导入页"在覆盖层里写库
        runBlocking {
            db.dao().putCourses(
                listOf(
                    Course(
                        id = 501, name = "热力学统计物理", short = "热力学统计物理",
                        credits = 3.0, teacher = "李四", week_from = 1, week_to = 18,
                    ),
                ),
            )
            db.dao().putSlots(
                listOf(
                    Slot(
                        id = 501, weekday = 3, course_id = 501, p_start = 1, p_end = 2,
                        time_text = "周三 1-2节", room = "C3-105", week_from = 1, week_to = 18,
                    ),
                ),
            )
        }

        val shown = runCatching {
            rule.waitUntil(10_000) {
                rule.onAllNodesWithText("热力学统计物理", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
        }.isSuccess
        assertTrue(
            "写库后课表页没有自己换成新课表 —— 覆盖层退出后用户看到的是旧课表",
            shown,
        )
    }
}