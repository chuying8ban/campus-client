package top.ccbase.campus.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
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
import top.ccbase.campus.net.CampusApi
import top.ccbase.campus.net.HttpReply
import top.ccbase.campus.net.Transport
import top.ccbase.campus.school.SchoolRecordsCache
import top.ccbase.campus.ui.me.MeScreen
import top.ccbase.campus.ui.records.AcademicScreen
import top.ccbase.campus.ui.theme.AppearanceStore
import top.ccbase.campus.ui.theme.CampusTheme

/**
 * 「融合门户」皮肤与 3.5.3 新页面出图（Robolectric，decorView.draw）。
 * 产物：/tmp/skin_grade.png（浅色 + 石油红 的教务·成绩页）、/tmp/skin_me_handbook.png（我的·学生手册入口）
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PortalSkinShotTest {

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun app() = ApplicationProvider.getApplicationContext<CampusApplication>()

    private val harvest = """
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

    private fun portalSkin() {
        // 必须走 setXxx 写进 prefs：CampusTheme 首次 bind(ctx) 会从 prefs 读回来，只改内存会被覆盖
        val ctx = rule.activity
        AppearanceStore.setTheme(ctx, AppearanceStore.LIGHT)
        AppearanceStore.setAccent(ctx, "diy:102:1.0")
        AppearanceStore.setBackground(ctx, AppearanceStore.BG_SOLID)
    }

    private fun shot(name: String) {
        Thread.sleep(500)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("/tmp/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT /tmp/$name.png")
    }

    @Test
    fun `融合门户皮肤的教务成绩页`() = runBlocking {
        val db = app().db
        withContext(Dispatchers.IO) { SchoolRecordsCache.save(db, harvest) }
        portalSkin()
        rule.activity.setContent { CampusTheme { AcademicScreen(db, initialPane = 1) } }
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("中华民族共同体概论", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        shot("skin_grade")
    }

    @Test
    fun `我的页里的学生手册入口`() = runBlocking {
        portalSkin()
        val db = app().db
        rule.activity.setContent {
            CampusTheme {
                // 真机上这层底色是 CampusApp 的 Scaffold 给的；单独渲染 MeScreen 时自己铺上
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier
                        .fillMaxSize()
                        .background(androidx.compose.material3.MaterialTheme.colorScheme.background),
                ) {
                    MeScreen(
                        ctx = rule.activity,
                        db = db,
                        api = CampusApi(transport = Transport { _, _, _, _ -> HttpReply(200, "{}") }),
                        version = "3.5.3",
                        onLogin = {},
                    )
                }
            }
        }
        runCatching { rule.waitUntil(10_000) { rule.onAllNodesWithText("本科生日常事务手册").fetchSemanticsNodes().isNotEmpty() } }
        runCatching { rule.onNodeWithText("本科生日常事务手册").performScrollTo() }
        shot("skin_me_handbook")
    }
}
