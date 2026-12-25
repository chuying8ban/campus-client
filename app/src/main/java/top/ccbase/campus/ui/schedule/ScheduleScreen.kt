package top.ccbase.campus.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ccbase.campus.CampusApplication
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.data.local.Course
import top.ccbase.campus.data.local.Slot
import top.ccbase.campus.domain.currentWeekNo
import top.ccbase.campus.domain.inWeek
import top.ccbase.campus.domain.semesterSummary
import top.ccbase.campus.domain.slotLabel
import top.ccbase.campus.domain.timeRows
import top.ccbase.campus.domain.weekNo
import top.ccbase.campus.domain.weeksShort
import top.ccbase.campus.domain.weeksWithClass
import top.ccbase.campus.ui.theme.C
import top.ccbase.campus.ui.theme.Digits
import java.time.LocalDate
import kotlinx.coroutines.flow.first

/**
 * 课表页 —— 周视图（时间 × 周一~周日）。
 *
 * 手机上 7 列很窄，所以单元格只放"短名 + 教室"，靠颜色区分科目；
 * 完整课程名在今日页看。周次可以左右翻，因为每门课的起止周不一样
 * （比如 3~19 周的课，翻到第 1 周就是空的 —— 那也算有用信息）。
 */
@Composable
fun ScheduleScreen(db: CampusDb, onUpdate: () -> Unit = {}, onEdit: () -> Unit = {}) {
    // 外层必须是 Box：详情面板要靠它做浮层。
    // 教训：把浮层塞进别处的 Box（比如"加载中"那个）会变成"点了没反应"。
    var pickedCourse by remember { mutableStateOf<Course?>(null) }
    // 滚动状态提到这一层：往下翻要能把这两颗按钮收起来（用户 2026-10-18 要求）
    val scroll = rememberScrollState()
    val collapsed by remember { derivedStateOf { scroll.value > 220 } }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            androidx.compose.animation.AnimatedVisibility(
                visible = !collapsed,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically(),
            ) {
                ScheduleQuickActions(onUpdate = onUpdate, onEdit = onEdit)
            }
            Box(Modifier.weight(1f)) {
                ScheduleBody(db = db, scroll = scroll, onPickCourse = { pickedCourse = it })
            }
        }
        pickedCourse?.let { picked ->
            CourseDetailPanel(db = db, course = picked, onClose = { pickedCourse = null })
        }
    }
}

/**
 * 课表页的两颗主操作（2026-10-18 用户："把这俩按钮重做一下，做好看一点"）。
 *
 * 旧版是 Material 的 TextButton —— 纯文字、无边界、挤在左上角，看起来像"两个可点的字"，
 * 和整页卡片风格也不搭。现在做成两颗等宽胶囊：主操作用紫色渐变+图标，次操作用卡片描边，
 * 一眼能分出主次；高度 42dp，两个按钮之间留 10dp，手指不会点错。
 */
@Composable
private fun ScheduleQuickActions(onUpdate: () -> Unit, onEdit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        QuickPill(
            icon = Icons.Filled.Refresh,
            label = "更新课表",
            primary = true,
            modifier = Modifier.weight(1f),
            onClick = onUpdate,
        )
        QuickPill(
            icon = Icons.Filled.Edit,
            label = "编辑课表",
            primary = false,
            modifier = Modifier.weight(1f),
            onClick = onEdit,
        )
    }
}

@Composable
private fun QuickPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(13.dp)
    Row(
        modifier
            .height(42.dp)
            .clip(shape)
            .background(
                if (primary) {
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        listOf(C.violet.copy(alpha = 0.26f), C.cyan.copy(alpha = 0.16f)),
                    )
                } else {
                    androidx.compose.ui.graphics.SolidColor(C.card)
                },
            )
            .border(1.dp, if (primary) C.violet.copy(alpha = 0.50f) else C.line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        androidx.compose.material3.Icon(
            icon,
            contentDescription = null,
            tint = if (primary) C.violet else C.txt2,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            color = if (primary) C.violet else C.txt2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ScheduleBody(
    db: CampusDb,
    scroll: androidx.compose.foundation.ScrollState,
    onPickCourse: (Course) -> Unit,
) {
    val ctx = LocalContext.current
    var slots by remember { mutableStateOf<List<Slot>>(emptyList()) }
    var courses by remember { mutableStateOf<List<Course>>(emptyList()) }
    var week by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    // 今天在第几周（「本周」按钮的目标）。和 week 分开存：week 是用户翻到的那一周，
    // 翻走后还要知道"家"在哪。
    var thisWeek by remember { mutableIntStateOf(0) }
    var semesterStart by remember { mutableStateOf("2026-08-31") }
    var termWeeks by remember { mutableIntStateOf(20) }
    // 「全部周次」总览（整学期所有时段一起画）与周次格面板，状态提到这一层：
    // 表体（列表视图 / 周视图）也要读它
    var allWeeks by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        (ctx.applicationContext as? CampusApplication)?.seedJob?.join()
        slots = db.dao().slots().first()
        courses = db.dao().courses().first()
        val start = db.dao().metaGet("semester_start") ?: "2026-08-31"
        semesterStart = start
        termWeeks = db.dao().metaGet("term_weeks")?.toIntOrNull() ?: 20
        week = weekNo(start, LocalDate.now())
        thisWeek = week
        loaded = true
    }
    // 进页面读一次是不够的：导入页是**盖在上面**的覆盖层，底下的课表页不会重新组合 ——
    // 导完点「完成」退回来看到的还是旧课表（要切走再切回才刷新）。
    // 这里改成跟着 Room 的 Flow 走：导入、云端回读、手动编辑后页面自己换。
    val slotFlow = remember { db.dao().slots() }
    LaunchedEffect(slotFlow) { slotFlow.collect { slots = it } }
    val courseFlow = remember { db.dao().courses() }
    LaunchedEffect(courseFlow) { courseFlow.collect { courses = it } }

    if (!loaded) {
        Box(Modifier.fillMaxSize().padding(22.dp)) {
            Text("正在读取课表…", color = C.txt3, fontSize = 13.sp)
        }
        return
    }

    val rng = weeksWithClass(slots)
    // 周次导航的范围：教务系统的下拉是**整学期 1..N**，不是"有课的周" ——
    // 空的周也要能点开看（开学第一周、结课后那几周），而且要兜住"今天在范围外"。
    // 种子/老数据的时段没有周次（week_from/week_to 全空）→ weeksWithClass 只有 1..1，
    // 这时更必须以学期周数（meta term_weeks）为准，否则周次条只剩一格。
    val navLast = maxOf(rng.last, termWeeks, thisWeek)
    val navRange = 1..navLast
    val palette = listOf(C.violet, C.cyan, C.amber, C.green, C.magenta, C.red)
    val rows = timeRows(slots)
    val todayWd = LocalDate.now().dayOfWeek.value

    // 横屏可用高度只有三百多 dp：表头一钉住，靠 weight(1f) 的课表格子就被挤成 0 高，
    // 看起来"横屏什么都没有"。所以外层整体可滚 —— 高度不够时滚一下就能看到课表。
    val land = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        // -------- 顶部：周次切换 --------
        Column(Modifier.padding(start = 22.dp, end = 22.dp, top = if (land) 8.dp else 30.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!land) Text("课表", color = C.cyan, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                // 学期概览：门数 + 学分 + 周次。学分来自教务课表 JSON 的 credits，
                // 以前只显示门数，等于把已经在手的数据白扔了（用户要的"学期概览"就是这行）。
                Text(
                    semesterSummary(courses).headline("第 ${rng.first}~${rng.last} 周"),
                    color = C.txt3, fontSize = 11.sp,
                )
            }
            Spacer(Modifier.height(16.dp))
            // 周次导航（2026-12-01 用户口径：**和学校教务系统一样**）
            //   · 「全部周次」= 总览：整学期所有时段一次性铺开（每块课标出它上哪几周），
            //     不是"选一周"的下拉 —— 用户原话：「开了全部周次之后，所有课都显示出来」。
            //   · 「本周」= 一键回到今天这一周的单周视图。
            //   · 单周视图里中间是 ‹ 第 N 周 ›；点标题还能摊开周次格，直接跳到某一周。
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeekNavPill(
                    label = "本周",
                    on = !allWeeks && week == thisWeek,
                    modifier = Modifier.width(74.dp),
                ) {
                    // 现算一次：跨零点/跨周后再点，跳的仍是"今天那一周"，不是打开页面时的快照
                    thisWeek = currentWeekNo(semesterStart, LocalDate.now(), navRange)
                    week = thisWeek
                    allWeeks = false
                    pickerOpen = false
                }
                Spacer(Modifier.weight(1f))
                if (allWeeks) {
                    // 别再写一次"全部周次"：右边那颗胶囊已经是这个意思了，
                    // 中间这行改成"这是整学期总览"的说明，读起来不重复
                    Text(
                        "全学期总览",
                        color = C.txt2, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(min = 78.dp),
                    )
                } else {
                    Arrow("‹") { if (week > navRange.first) week-- }
                    Text(
                        "第 $week 周",
                        color = C.txt, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                        style = Digits, textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(min = 78.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { pickerOpen = !pickerOpen },
                    )
                    Arrow("›") { if (week < navRange.last) week++ }
                }
                Spacer(Modifier.weight(1f))
                WeekNavPill(
                    label = "全部周次",
                    on = allWeeks,
                    modifier = Modifier.width(74.dp),
                ) {
                    allWeeks = !allWeeks
                    if (allWeeks) pickerOpen = false
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = pickerOpen && !allWeeks,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically(),
            ) {
                WeekPicker(
                    rng = navRange,
                    week = week,
                    thisWeek = thisWeek,
                    onPick = { w ->
                        week = w
                        // 选完就收起（教务系统的下拉也是选完即关），不然要手动再点一次才看见表
                        pickerOpen = false
                    },
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
        }

        // 刷新条（课表/任务从服务器重取）
        Spacer(Modifier.height(4.dp))

        // （原来这里还有一行「一 二 三 四 五 六 日」的旧表头：它是老版周视图的表头，
        //   固定 7 列，而现在的表格只画"有课的星期"（常见 5 列），两行叠在一起列数还对不齐，
        //   看着很乱。表格自己有「星期一…星期五」表头，所以这行删掉。）

        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
        ) {
            // 竖屏**默认也走周视图**（2026-09-17 用户要求"做成教务系统那种形式的，这样直观"）。
            // 之前竖屏默认列表，是因为老版周视图把一课压成 40dp 小方块、名字截成四行；
            // 现在行按节次排、课块跨节、块里写全名+教室+教师，窄屏也读得下来。
            // 列表保留为备用视图（一门课一行，横向信息最全）。
            var listMode by remember { mutableStateOf(false) }
            Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("周视图" to false, "列表" to true).forEach { (label, mode) ->
                    val on = mode == listMode
                    // 未选中那个以前是"深底 + 灰字"，几乎看不见（用户反馈「上面的按钮看不清」）。
                    // 改成亮字 + 一圈描边，两个按钮都能看清哪个是当前态。
                    Text(
                        label,
                        color = if (on) C.bg else C.txt, fontSize = 11.5.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .background(if (on) C.cyan else C.card, RoundedCornerShape(20.dp))
                            .then(
                                if (on) Modifier
                                else Modifier.border(1.dp, C.line, RoundedCornerShape(20.dp)),
                            )
                            .clickable { listMode = mode }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    if (listMode) "一门课一行，时间/教师/教室都写全" else "和教务一样的表：左边节次、右边一周",
                    color = C.txt3, fontSize = 10.sp,
                )
            }
            if (listMode) {
                (1..7).forEach { wd ->
                    val day = slots
                        .filter { it.weekday == wd && (allWeeks || it.inWeek(week)) }
                        .sortedBy { it.p_start ?: 0 }
                    // 没课的那天也要留着（用户："不要把那一天删了"），只把内容降级成一行说明
                    run {
                        val isToday = wd == todayWd
                        Text(
                            "周" + "一二三四五六日"[wd - 1] + if (isToday) " · 今天" else "",
                            color = if (isToday) C.violet else C.txt2,
                            fontSize = 12.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 12.dp, bottom = 5.dp),
                        )
                        day.forEach { s ->
                            val c = courses.firstOrNull { it.id == s.course_id }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = c != null) { c?.let(onPickCourse) }
                                    .padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    slotLabel(s),
                                    color = C.cyan, fontSize = 11.sp, style = Digits,
                                    modifier = Modifier.width(96.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(c?.name ?: "?", color = C.txt, fontSize = 12.5.sp)
                                    val sub = listOfNotNull(
                                        // 总览里"哪几周上"比教师名有用（同一格会叠着不同周次的课）
                                        if (allWeeks) weeksShort(s) else c?.teacher?.takeIf { it.isNotBlank() },
                                        s.room,
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(sub, color = C.txt3, fontSize = 10.5.sp)
                                    }
                                }
                            }
                        }
                        if (day.isEmpty()) {
                            Text(
                                "这天没课",
                                color = C.txt3, fontSize = 11.sp,
                                modifier = Modifier.padding(vertical = 3.dp),
                            )
                        }
                    }
                }
            } else {
                // 教务系统那张表：左边节次+时间，右边周一到周日，课占整块。
                WeekGrid(
                    slots = slots,
                    courses = courses,
                    // null = 全部周次总览
                    week = if (allWeeks) null else week,
                    todayWd = todayWd,
                    onPickCourse = onPickCourse,
                )
            }
        }
    }
}

@Composable
private fun Arrow(glyph: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(0.8.dp, C.lineHi, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = C.txt2, fontSize = 17.sp)
    }
}

/**
 * 周次导航上的胶囊（「本周」/「全部周次」）。
 *
 * `on` = 当前是否已处于该状态：本周选中时染紫、全部周次摊开时染青，
 * 一眼能看出"我翻走了没有""面板是不是开着"。
 */
@Composable
private fun WeekNavPill(
    label: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    val tint = if (label == "本周") C.violet else C.cyan
    Box(
        modifier
            .height(32.dp)
            .clip(shape)
            .background(if (on) tint.copy(alpha = 0.18f) else C.card)
            .border(1.dp, if (on) tint.copy(alpha = 0.60f) else C.line, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (on) tint else C.txt2,
            fontSize = 11.5.sp,
            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 「全部周次」面板：1..N 的周次格，五列一行。
 *
 * 和教务系统那个下拉同构：当前查看的周填色，今天所在的周描紫边，
 * 点任意一格直接跳过去（选完由调用方收起面板）。
 */
@Composable
private fun WeekPicker(
    rng: IntRange,
    week: Int,
    thisWeek: Int,
    onPick: (Int) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(C.card)
            .border(1.dp, C.line, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("全部周次", color = C.txt2, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(
                if (thisWeek in rng) "本周 = 第 $thisWeek 周" else "本学期共 ${rng.last - rng.first + 1} 周",
                color = C.violet, fontSize = 10.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        // 固定五列（不用 FlowRow：compose 版本里它还是实验 API，换列数会跳版式）
        rng.toList().chunked(5).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.forEach { w ->
                    WeekCell(
                        week = w,
                        selected = w == week,
                        isThis = w == thisWeek,
                        modifier = Modifier.weight(1f),
                        onClick = { onPick(w) },
                    )
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

/** 单个周次格。 */
@Composable
private fun WeekCell(
    week: Int,
    selected: Boolean,
    isThis: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier
            .height(34.dp)
            .clip(shape)
            .background(
                when {
                    selected -> C.cyan
                    isThis -> C.violet.copy(alpha = 0.16f)
                    else -> C.cardHi
                },
            )
            .border(
                1.dp,
                when {
                    selected -> C.cyan
                    isThis -> C.violet.copy(alpha = 0.55f)
                    else -> C.line
                },
                shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$week",
            color = when {
                selected -> C.bg
                isThis -> C.violet
                else -> C.txt
            },
            fontSize = 12.sp,
            fontWeight = if (selected || isThis) FontWeight.SemiBold else FontWeight.Normal,
            style = Digits,
        )
    }
}
