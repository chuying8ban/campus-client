package top.ccbase.campus.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import top.ccbase.campus.CampusApplication
import top.ccbase.campus.school.SchoolRecordsCache
import top.ccbase.campus.ui.records.GradeScreen
import top.ccbase.campus.ui.theme.CampusTheme

/**
 * 成绩页的「每门课详细成绩」（2026-12-28 用户口径）—— 真渲染，钉住明细字段真的上屏。
 * 页面全部数据来自本机快照（SchoolRecordsCache），不碰网络。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GradeScreenDetailTest {

    @get:Rule
    val rule = createComposeRule()

    private fun app() = ApplicationProvider.getApplicationContext<CampusApplication>()

    @Test
    fun `成绩页把每门课的明细字段都渲染出来`() = runBlocking {
        val db = app().db
        val harvest = """
        {"grades":{"arrays":[],"tables":[]},
         "gradeInfo":{"semesterId2studentGrades":{"82":[
          {"id":1353856,"semesterId":82,"semesterName":"2026-2027学年秋季学期","courseCode":"160844M010",
           "courseName":"中华民族共同体概论","lessonCode":"160844M010.03","lessonName":"计算机类26-[4-6]班",
           "credits":3.0,"courseType":"理论课（含实践）","courseProperty":"必修","gaGrade":"90",
           "passed":true,"gp":4,"gradeTotalDetail":"结课总成绩:90","published":true}
        ]}},
         "gpaRank":{"gpa":3.52,"rank":170,"majorStdCount":235,"rankRate":72.34,
                    "adminclassRank":13,"adminclassStdCount":31,"adminclassRankRate":41.94}}
        """.trimIndent()
        withContext(Dispatchers.IO) { SchoolRecordsCache.save(db, harvest) }

        rule.setContent { CampusTheme { GradeScreen(db) } }
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("中华民族共同体概论", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        listOf(
            "GPA 3.52",
            "专业排名 170/235",
            "班级排名 13/31",
            "课程代码 160844M010",
            "教学班 160844M010.03",
            "修读班级 计算机类26-[4-6]班",
            "必修",
            "理论课（含实践）",
            "结课总成绩:90",
            "已通过",
        ).forEach { t ->
            assertTrue(
                "成绩页缺了明细字段：$t",
                rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty(),
            )
        }
    }
}
