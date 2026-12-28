package top.ccbase.campus.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 接线契约测试。
 *
 * **为什么要有这个测试**：监控页写好之后，`CampusTab.GRAB ->` 这个分支在某次改动里
 * 悄无声息地消失了 —— 文件照常编译、测试全绿，但用户装上看到的是"P0 空壳"。
 * 因为原来的测试只挂了 `GrabScreen(ctx)` 本身，**从没从 tab 入口进去看过**。
 *
 * 页面函数测对了 ≠ 用户点得到。入口接线必须单独钉住：
 *   1. 每个「不是空壳」的 tab 都要有真实分支，且分支在 `else -> ShellScreen` **之前**
 *      （Kotlin 的 when 按顺序匹配，落在 else 后面就是死代码，只有警告不报错）
 *   2. 底部 tab 栏：看板**过滤掉**（入口在「我的」页）；监控那一格**人人都有**
 *      （不再按登录时缓存的 can_grab 显隐 —— 用户 2026-09-30：不重新登录也要看得见）
 *
 * 这是源码级断言：跑得快、不需要 Robolectric，专门咬"接线被删了"这一类回归。
 */
class TabWiringTest {

    private val src = File("src/main/java/top/ccbase/campus/ui/CampusApp.kt").readText()



    /**
     * 真实的 tab 分支出现的位置（行号）。
     *
     * 必须**只在 tab 分发的 when 之后**找：同一个文件里还有一处 `CampusTab.GRAB -> C.amber`
     * （底部图标配色），不限定范围会先匹配到它 —— 这条测试第一版就栽在这儿。
     */
    private fun branchLine(tab: String): Int {
        val lines = src.lines()
        val start = lines.indexOfFirst {
            it.contains("when (shown)") || it.contains("when (val tab =")
        }
        return lines.withIndex().firstOrNull { (i, l) ->
            i > start && l.contains("CampusTab.$tab ->")
        }?.index ?: -1
    }

    private fun elseLine(): Int =
        src.lines().indexOfFirst { it.trim().startsWith("else -> ShellScreen") }



    @Test
    fun `教务 tab 必须接真实页面而且同时装空教室和成绩`() {
        // 2026-12-28 用户口径：「在 app 底下加一个教务的板块，把空教室查询和成绩查询都放进去」。
        // 抢课页当年就是"页面测过了、入口没接线"，用户装上看到空壳。新 tab 一律照这条钉。
        val i = branchLine("ACADEMIC")
        assertTrue("CampusTab.ACADEMIC 没有分支 —— 点进去会看到'空壳'页", i >= 0)
        assertTrue("ACADEMIC 分支里必须挂 AcademicScreen", src.lines()[i].contains("AcademicScreen"))
        val ac = File("src/main/java/top/ccbase/campus/ui/records/AcademicScreen.kt").readText()
        assertTrue("教务板块里必须有空教室", ac.contains("RoomFreeScreen("))
        assertTrue("教务板块里必须有成绩", ac.contains("GradeScreen("))
        assertTrue("校园板块里必须到梦空间", ac.contains("DreamScreen("))
        assertTrue("校园板块里必须有校园通知", ac.contains("NoticesScreen("))
        assertTrue("底部标签名要改成「校园」", src.contains("ACADEMIC(\"校园\""))
        // 旧的「空教室」独立 tab 与「成绩」次页入口都并进来了：不许留重复入口
        assertTrue("CampusTab.ROOMFREE 已并进 ACADEMIC", !src.contains("CampusTab.ROOMFREE"))
        assertTrue("CampusTab.GRADE 已并进 ACADEMIC", !src.contains("CampusTab.GRADE"))
        val me = File("src/main/java/top/ccbase/campus/ui/me/MeScreen.kt").readText()
        assertTrue("「我的」里不再留第二个成绩入口", !me.contains("onOpenGrade"))
    }

    @Test
    fun `学习库已经从底部标签栏撤掉_换成了空教室`() {
        // 2026-12-25 用户口径：「把学习库功能取消掉，换成空教室」。
        // 底部标签栏不许再有 LIBRARY（枚举/分支/配色都不行），也不许再挂 LearningHub。
        assertTrue("CampusTab.LIBRARY 必须撤掉", !src.contains("CampusTab.LIBRARY"))
        assertTrue("底部标签栏不许再挂 LearningHub", !src.contains("LearningHub("))
        assertTrue("CampusTab 枚举里的 学习库 标签要换掉", !src.contains("LIBRARY(\"学习库\""))
    }

    @Test
    fun `所有真实 tab 的分支都要在 else 之前`() {
        val e = elseLine()
        assertTrue("找不到 else -> ShellScreen，这个测试需要跟着改", e >= 0)
        listOf("TODAY", "SCHEDULE", "ACADEMIC", "ME").forEach { tab ->
            val i = branchLine(tab)
            assertTrue("$tab 没有分支", i >= 0)
            assertTrue("$tab 的分支落在 else 之后 → 是死代码，永远走不到（Kotlin 只给警告）", i < e)
        }
    }

    @Test
    fun `学生手册入口在_我的_里并且走Links打开`() {
        // 2026-12-28 用户给的在线文档：「本科阶段学生手册…找一个合适的地方放进去」。
        val me = File("src/main/java/top/ccbase/campus/ui/me/MeScreen.kt").readText()
        assertTrue(me.contains("https://www.kdocs.cn/l/cp5zBN3YXOlO"))
        assertTrue(me.contains("本科生日常事务手册"))
        assertTrue("手册外链必须走 Links.open，不许裸 ACTION_VIEW", me.contains("Links.open("))
    }

    @Test
    fun `看板整个功能已删干净`() {
        // 2026-10-21 用户口径：「密码和看板功能已经无用了，删掉这俩功能吧」。
        // 删功能要删干净：枚举、页面、入口、路由一处都不能留 —— 只删入口会留下一堆点不到的死页面。
        val me = File("src/main/java/top/ccbase/campus/ui/me/MeScreen.kt").readText()
        assertTrue("「我的」里不许再有看板入口", !me.contains("onOpenBoard"))
        assertTrue("看板那一节的文案也要清掉", !me.contains("历史活动记录"))
        assertTrue("CampusTab 里不许再留 BOARD", !src.contains("CampusTab.BOARD"))
        assertTrue("board 包下的页面文件要删掉",
            !File("src/main/java/top/ccbase/campus/ui/board/BoardScreen.kt").exists())
        assertTrue("看板的纯逻辑要删掉",
            !File("src/main/java/top/ccbase/campus/domain/Board.kt").exists())
    }

    @Test
    fun `密码一节已删干净`() {
        val me = File("src/main/java/top/ccbase/campus/ui/me/MeScreen.kt").readText()
        assertTrue("「我的」里不许再有删除旧密码的入口",
            !me.contains("删除服务器上的旧教务密码"))
        assertTrue("也不许再调 deleteCredentials 这个接口", !me.contains("deleteCredentials"))
    }

    @Test
    fun `课表页要有把时间写全的列表视图`() {
        val s = File("src/main/java/top/ccbase/campus/ui/schedule/ScheduleScreen.kt").readText()
        assertTrue("课表要有「列表」视图开关", s.contains("\"列表\" to true"))
        assertTrue("列表里要写全课程名（不能截字）", s.contains("c?.name ?: \"?\""))
        assertTrue("列表里要写出教室和教师", s.contains("c?.teacher?.takeIf"))
        // 时间列一律走节次标签：线上 time_text 是「周一 1-2节」这种带星期的串，
        // 直接显示会把星期重复一遍，也不该拿它做行列的键（那正是"整页斜线"的成因）。
        assertTrue("列表的时间列要用节次标签 slotLabel", s.contains("slotLabel(s)"))
        // 网格本体已抽到 ui/schedule/WeekGrid.kt（行键是节次段起始节），所以改读那个文件 ——
        // 断言的意思没变：行的键必须是节次，绝不能是带星期的 time_text。
        val grid = File("src/main/java/top/ccbase/campus/ui/schedule/WeekGrid.kt").readText()
        // 用户要求「左边就一节一节地来」后，单节行轴搬到了 domain 层
        // （domain/WeekGrid.kt），UI 层只负责画。断言跟着指到正确的文件。
        val gridDom = File("src/main/java/top/ccbase/campus/domain/WeekGrid.kt").readText()
        assertTrue(
            "网格的课块必须按节次起画（p_start 就是行节次），不能拿 time_text 当键",
            gridDom.contains("(it.p_start ?: -1) == unit"),
        )
        assertTrue("行轴是一节一行（unitRange）", gridDom.contains("fun unitRange("))
        assertTrue("左列不能再用「N-M 节」这种把几节并成一块的标签", !grid.contains("\" 节\""))
    }

    /**
     * 用户原话：「要在app和网站里做一下安全声明，告诉用户密码隐藏等信息，让用户放心」。
     *
     * 迁移后这条钉的是**新事实**。旧版声明承诺"服务端 AES-GCM 加密保管你的教务密码"，
     * 那套做法已退役 —— 现在根本不收密码，再写"我们加密存着"就是假承诺（比不写更伤信任）。
     *  ① 入口在我的页**明处**（不是只能改地址进的隐藏页，用户反复强调过讨厌那种）；
     *  ② 整页声明写清：只在官方 HTTPS 页输入 / App 不读取不保存 / 不发给我们的服务器 /
     *     导入结束清 Cookie+网页存储+缓存 / 旧版本存过的凭据可删；
     *  ③ 反向断言：不许再出现"服务端加密保管密码"这类已不成立的承诺。
     */
    @Test
    fun `安全声明要从我的页明处点进去且写清关键事实`() {
        val me = File("src/main/java/top/ccbase/campus/ui/me/MeScreen.kt").readText()
        assertTrue("我的页要有「安全与隐私」入口", me.contains("\"安全与隐私\""))
        assertTrue("入口要说明它讲什么（不能只有一个词）", me.contains("hint = \"你的教务密码"))

        val app = File("src/main/java/top/ccbase/campus/ui/CampusApp.kt").readText()
        assertTrue("入口要真的接上页面", app.contains("SafetyScreen("))

        val safety = File("src/main/java/top/ccbase/campus/ui/me/SafetyScreen.kt").readText()
        assertTrue("声明要写清密码只在官方 HTTPS 页输入",
            safety.contains("官方") && safety.contains("HTTPS"))
        assertTrue("声明要写清 App 不读取、不保存密码",
            safety.contains("不读取") && safety.contains("不保存"))
        assertTrue("声明要写清不把密码/Cookie 发给我们的服务器", safety.contains("我们的服务器"))
        assertTrue("声明要写清导入结束即清理（Cookie/网页存储/缓存）",
            safety.contains("Cookie") && safety.contains("网页存储") && safety.contains("缓存"))
        assertTrue(
            "声明不该再指着「我的」里的一键删除入口 —— 那个入口 2026-10-21 已随「密码」一节一起撤掉",
            !safety.contains("一键删除"),
        )
        assertTrue(
            "声明不该再承诺「服务端加密保管你的密码」—— 已经根本不收密码了，写上就是假承诺",
            !safety.contains("AES-GCM"),
        )
        assertTrue(
            "声明不该再说教务密码存在服务器上（凭据上传路径已退役）",
            !safety.contains("服务器管理员可读"),
        )

        // 登录/导入那一页也要**自己**说清（不能只靠别处指个链接）
        val flow = File("src/main/java/top/ccbase/campus/school/SchoolImportFlow.kt").readText()
        assertTrue("导入页要写明 App 不读取密码", flow.contains("不读取"))
        assertTrue("导入页要写明课表默认不发服务器", flow.contains("不会发给任何服务器"))
    }


}
