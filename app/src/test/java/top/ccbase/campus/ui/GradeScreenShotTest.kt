package top.ccbase.campus.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.ccbase.campus.CampusApplication
import top.ccbase.campus.school.SchoolRecordsCache
import top.ccbase.campus.ui.records.AcademicScreen
import top.ccbase.campus.ui.theme.CampusTheme

/**
 * 把底部「教务」板块的成绩页渲染成 PNG，看排版用（Robolectric 下 captureToImage 会卡，
 * 直接 decorView.draw —— 同 ScheduleEditorShotTest）。
 * 产物：/tmp/academic_grade.png
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GradeScreenShotTest {

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun app() = ApplicationProvider.getApplicationContext<CampusApplication>()

    @Test
    fun `教务板块的成绩页`() {
        val db = app().db
        val harvest = """
        {"grades":{"arrays":[{"name":"studentStageGrades","rows":[
          {"courseName":"形势与政策","credits":2.0,"gp":4.2,"gaGrade":"92","courseCode":"100844X015",
           "courseProperty":"必修","courseType":"理论课（不含实践）","lessonCode":"100844X015.12",
           "lessonName":"计算机类26-[6-7]班","passed":true,"published":true,"semesterId":82,
           "semesterName":"2026-2027学年秋季学期","gradeTotalDetail":"结课总成绩:92"}
        ]}],"tables":[]},
         "gradeInfo":{"semesterId2studentGrades":{"82":[
          {"id":1,"semesterId":82,"semesterName":"2026-2027学年秋季学期","courseCode":"160844M010",
           "courseName":"中华民族共同体概论","lessonCode":"160844M010.03","lessonName":"计算机类26-[4-6]班",
           "credits":3.0,"courseType":"理论课（含实践）","courseProperty":"必修","gaGrade":"90",
           "passed":true,"gp":4,"gradeTotalDetail":"结课总成绩:90","published":true},
          {"id":2,"semesterId":82,"semesterName":"2026-2027学年秋季学期","courseCode":"161200X016",
           "courseName":"军事训练","lessonCode":"161200X016.24","lessonName":"计算机类26-[1-7]班",
           "credits":1.0,"courseType":"集中性实践环节","courseProperty":"必修","gaGrade":"93",
           "passed":true,"gp":4.3,"gradeTotalDetail":"结课总成绩:93","published":true},
          {"id":3,"semesterId":82,"semesterName":"2026-2027学年秋季学期","courseCode":"160844X002",
           "courseName":"思想道德与法治社会实践","lessonCode":"160844X002.18","lessonName":"计算机类26-[4-6]班",
           "credits":1.0,"courseType":"集中性实践环节","courseProperty":"必修","gaGrade":"通过",
           "passed":true,"gp":null,"gradeTotalDetail":"结课总成绩:通过","published":true},
          {"id":4,"semesterId":82,"semesterName":"2026-2027学年秋季学期","courseCode":"160844M003",
           "courseName":"思想道德与法治","lessonCode":"160844M003.18","lessonName":"计算机类26-[4-6]班",
           "credits":2.0,"courseType":"理论课（不含实践）","courseProperty":"必修","gaGrade":"74",
           "passed":true,"gp":2.4,"gradeTotalDetail":"结课总成绩:74","published":true}
        ]}},
         "gpaRank":{"gpa":3.52,"rank":170,"majorStdCount":235,"rankRate":72.34,
                    "adminclassRank":13,"adminclassStdCount":31,"adminclassRankRate":41.94}}
        """.trimIndent()
        runBlocking { withContext(Dispatchers.IO) { SchoolRecordsCache.save(db, harvest) } }

        rule.activity.setContent { CampusTheme { AcademicScreen(db, initialPane = 1) } }
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("中华民族共同体概论", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(600)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        val out = File("/tmp/academic_grade.png")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT -> ${out.absolutePath} ${bmp.width}x${bmp.height}")
    }
}
