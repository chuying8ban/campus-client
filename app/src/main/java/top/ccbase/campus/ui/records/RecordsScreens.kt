package top.ccbase.campus.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.school.EamsRecords
import top.ccbase.campus.school.ExamEntry
import top.ccbase.campus.school.GradeEntry
import top.ccbase.campus.school.SchoolProgram
import top.ccbase.campus.school.SchoolProgramCache
import top.ccbase.campus.school.SchoolRecordsCache
import top.ccbase.campus.ui.theme.C
import top.ccbase.campus.ui.theme.pageSurface
import top.ccbase.campus.ui.theme.Digits

/**
 * 考试安排 / 成绩单 —— 这两个页面是「导入课表时顺手从教务读回来的快照」，
 * 不是实时接口（教务这两页没有 JSON 接口，只能扒 HTML，见 `EamsRecords` 的注释）。
 *
 * 所以页面的口径必须诚实：
 *  - 顶部写明**这份是什么时候读的**，以及在哪儿刷新（更新课表时一起刷）；
 *  - 空就说空（"这次读取时教务里还没有考试安排"），不摆一张空卡片；
 *  - 没有数据也绝不显示 0 分 / 0 学分那种"看起来像成绩"的东西。
 */
/**
 * 注意：这里**不画返回箭头**。子页的「‹ 返回」由 CampusApp 的悬浮条统一提供，
 * 两处都画就是一行"‹ 返回"加一行"‹ 考试安排"——2026-10-18 用户截图点出来的重复。
 */
@Composable
fun ExamScreen(db: CampusDb) {
    RecordsScaffold("考试安排", db) { records, at ->
        val exams = records?.exams.orEmpty()
        if (exams.isEmpty()) {
            item {
                EmptyHint(
                    "这次读取时教务里还没有考试安排。",
                    "期末前教务会把考试时间、考场放出来；到「课表 → 更新课表」重读一次就会带过来。",
                )
            }
            return@RecordsScaffold
        }
        val today = LocalDate.now()
        items(exams) { e -> ExamRow(e, today) }
        item { SourceNote(at) }
    }
}

@Composable
fun GradeScreen(db: CampusDb) {
    // 培养方案完成情况（学分进度）—— 跟成绩单同一趟从教务读回来，独立缓存
    var program by remember { mutableStateOf<SchoolProgram?>(null) }
    var programAt by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val (p, t) = withContext(Dispatchers.IO) {
            SchoolProgramCache.load(db) to SchoolProgramCache.updatedAt(db)
        }
        program = p
        programAt = t
    }
    RecordsScaffold("成绩", db) { records, at ->
        val grades = records?.grades.orEmpty()
        if (grades.isNotEmpty()) item { GradeSummary(records!!) }
        program?.let { item { ProgramProgress(it, programAt) } }
        if (grades.isEmpty()) {
            item {
                EmptyHint(
                    "还没有可显示的成绩。",
                    "教务通常在期末后几天出成绩；到「课表 → 更新课表」重读一次就会带过来。",
                )
            }
        } else {
            items(grades) { g -> GradeRow(g) }
        }
        item { SourceNote(at) }
    }
}

/**
 * 学分进度卡片：教务「培养方案完成情况」里的 要求 / 已通过 / 在读 / 未完成。
 *
 * 口径照教务：passedCredits 已通过、takingCredits 在读（本学期在修）、failedCredits 还没拿到的
 * （含还没修的，**不是挂科**）；「还差」= 要求 − 已通过，自己算，不等同于 failedCredits。
 */
@Composable
private fun ProgramProgress(p: SchoolProgram, at: String?) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp)
            .background(C.card, RoundedCornerShape(14.dp)).padding(14.dp),
    ) {
        Text("培养方案学分进度", fontSize = 13.sp, color = C.txt2)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "要求 " + (p.requireCredits?.let { trimZeros(it) } ?: "—") + " 学分",
                fontSize = 14.sp, color = C.txt, style = Digits,
            )
            Spacer(Modifier.weight(1f))
            p.remainingCredits?.let {
                Text("还差 ${trimZeros(it)} 学分", fontSize = 14.sp, color = C.txt, style = Digits)
            }
        }
        val req = p.requireCredits
        if (req != null && req > 0) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().height(6.dp)
                    .background(C.line, RoundedCornerShape(3.dp)),
            ) {
                val frac = ((p.passedCredits ?: 0.0) / req).toFloat().coerceIn(0f, 1f)
                Box(
                    Modifier.fillMaxWidth(frac).height(6.dp)
                        .background(C.green, RoundedCornerShape(3.dp)),
                )
            }
        }
        val parts = listOfNotNull(
            p.passedCredits?.let { "已通过 ${trimZeros(it)}" },
            p.takingCredits?.let { "在读 ${trimZeros(it)}" },
            p.failedCredits?.let { "未完成 ${trimZeros(it)}" },
        )
        if (parts.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(parts.joinToString(" · "), fontSize = 12.sp, color = C.txt2, style = Digits)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "来自教务「培养方案完成情况」；未完成含还没修的学分，不等于挂科" +
                (at?.let { " · $it 更新" } ?: ""),
            fontSize = 10.sp, color = C.txt3,
        )
    }
}

// ------------------------------------------------------------------ 骨架

@Composable
private fun RecordsScaffold(
    title: String,
    db: CampusDb,
    content: androidx.compose.foundation.lazy.LazyListScope.(EamsRecords?, String?) -> Unit,
) {
    var records by remember { mutableStateOf<EamsRecords?>(null) }
    var at by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val (r, t) = withContext(Dispatchers.IO) {
            SchoolRecordsCache.load(db) to SchoolRecordsCache.updatedAt(db)
        }
        records = r
        at = t
        loaded = true
    }

    Column(Modifier.fillMaxSize().pageSurface) {
        Row(
            // top 从 26 提到 44：上面那条悬浮「‹ 返回」占着顶部，标题要让它
            Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 44.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = C.txt)
        }
        if (!loaded) {
            Text("正在读取…", color = C.txt3, fontSize = 13.sp, modifier = Modifier.padding(22.dp))
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 28.dp),
        ) {
            content(records, at)
        }
    }
}

// ------------------------------------------------------------------ 考试

@Composable
private fun ExamRow(e: ExamEntry, today: LocalDate) {
    val days = e.daysFrom(today)
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.name.orEmpty(), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = C.txt)
            Spacer(Modifier.weight(1f))
            // 倒计时只在"未来 60 天内"给，太远的写成日期就够，免得天天看着一个巨大的数字
            if (days != null && days in 0..60) {
                Text(
                    when (days) {
                        0L -> "今天"
                        1L -> "明天"
                        else -> "$days 天后"
                    },
                    fontSize = 12.sp, color = if (days <= 3) C.red else C.txt2, style = Digits,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        val line = listOfNotNull(e.time, e.room?.let { "考场 $it" }).joinToString(" · ")
        if (line.isNotBlank()) Text(line, fontSize = 12.sp, color = C.txt2)
        val tags = listOfNotNull(e.type, e.status).filter { it.isNotBlank() }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(tags.joinToString(" · "), fontSize = 11.sp, color = C.txt3)
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
    }
}

// ------------------------------------------------------------------ 成绩

@Composable
private fun GradeSummary(records: EamsRecords) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp)
            .background(C.card, RoundedCornerShape(14.dp)).padding(14.dp),
    ) {
        Text("${records.grades.size} 门课程", fontSize = 13.sp, color = C.txt2)
        Spacer(Modifier.height(6.dp))
        Row {
            records.averagePoint?.let {
                Text(
                    "平均绩点 " + String.format("%.2f", it),
                    fontSize = 14.sp, color = C.txt, style = Digits,
                )
            }
            if (records.totalCredits > 0) {
                Spacer(Modifier.width(16.dp))
                Text("已修 ${trimZeros(records.totalCredits)} 学分", fontSize = 14.sp, color = C.txt, style = Digits)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("平均绩点按教务给的单科绩点直接平均（未按学分加权）", fontSize = 10.sp, color = C.txt3)
    }
}

private fun trimZeros(v: Double): String =
    if (v == Math.floor(v)) v.toInt().toString() else v.toString()

@Composable
private fun GradeRow(g: GradeEntry) {
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(g.name.orEmpty(), fontSize = 14.sp, color = C.txt)
            val sub = listOfNotNull(
                g.credits?.let { "$it 学分" },
                g.point?.let { "绩点 $it" },
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(sub, fontSize = 11.sp, color = C.txt3)
            }
        }
        Text(g.score ?: "—", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = C.txt, style = Digits)
    }
}

// ------------------------------------------------------------------ 共用

@Composable
private fun EmptyHint(title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Text(title, fontSize = 14.sp, color = C.txt2)
        Spacer(Modifier.height(6.dp))
        Text(body, fontSize = 12.sp, lineHeight = 19.sp, color = C.txt3)
    }
}

@Composable
private fun SourceNote(at: String?) {
    Spacer(Modifier.height(18.dp))
    Text(
        "读自教务「" + "考试信息 / 学生成绩单" + "」" +
            (at?.let { "，本机快照 $it" } ?: "") +
            "。更新课表时会一起刷新；只保存在这台手机上。",
        fontSize = 10.sp, lineHeight = 16.sp, color = C.txt3,
    )
}
