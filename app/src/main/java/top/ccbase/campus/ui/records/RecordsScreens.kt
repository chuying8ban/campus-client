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
fun GradeScreen(db: CampusDb, embedded: Boolean = false) {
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
    RecordsScaffold("成绩", db, embedded = embedded) { records, at ->
        val grades = records?.grades.orEmpty()
        if (records != null && (grades.isNotEmpty() || records.gpaRank != null)) item { GradeSummary(records) }
        program?.let { item { ProgramProgress(it, programAt) } }
        if (grades.isEmpty()) {
            item {
                EmptyHint(
                    "还没有可显示的成绩。",
                    "教务通常在期末后几天出成绩；到「课表 → 更新课表」重读一次就会带过来。",
                )
            }
        } else {
            // 按学期分组：每学期一个标题，下面每门课一张明细卡（全部字段都摊开）。
            grades.groupBy { it.semesterName?.takeIf { s -> s.isNotBlank() } ?: "其他学期" }
                .forEach { (sem, list) ->
                    item(key = "sem:$sem") { SemesterHeader(sem, list) }
                    list.forEach { g -> item { GradeCard(g) } }
                }
        }
        item { SourceNote(at) }
    }
}

@Composable
private fun SemesterHeader(name: String, list: List<GradeEntry>) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = C.txt2)
        Spacer(Modifier.weight(1f))
        Text("${list.size} 门", fontSize = 11.5.sp, color = C.txt3, style = Digits)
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
    embedded: Boolean = false,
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

    Column(Modifier.fillMaxSize().let { if (embedded) it else it.pageSurface }) {
        if (!embedded) {
            Row(
                // top 从 26 提到 44：上面那条悬浮「‹ 返回」占着顶部，标题要让它
                Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 44.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = C.txt)
            }
        }
        if (!loaded) {
            Text("正在读取…", color = C.txt3, fontSize = 13.sp, modifier = Modifier.padding(22.dp))
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 22.dp, end = 22.dp,
                top = if (embedded) 6.dp else 0.dp, bottom = 28.dp,
            ),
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
    val r = records.gpaRank
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp)
            .background(C.card, RoundedCornerShape(14.dp)).padding(14.dp),
    ) {
        Text("${records.grades.size} 门课程", fontSize = 13.sp, color = C.txt2)
        Spacer(Modifier.height(6.dp))
        if (r?.gpa != null) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("GPA " + String.format("%.2f", r.gpa), fontSize = 17.sp, color = C.txt, style = Digits)
                if (records.totalCredits > 0) {
                    Spacer(Modifier.width(14.dp))
                    Text("已修 ${trimZeros(records.totalCredits)} 学分", fontSize = 13.sp, color = C.txt2, style = Digits)
                }
            }
            r.rank?.let { rank ->
                Spacer(Modifier.height(5.dp))
                Text(
                    "专业排名 ${rank}/${r.majorStdCount ?: "—"}" + rateText(r.rankRate),
                    fontSize = 13.sp, color = C.txt2, style = Digits,
                )
            }
            r.adminclassRank?.let { rank ->
                Spacer(Modifier.height(3.dp))
                Text(
                    "班级排名 ${rank}/${r.adminclassStdCount ?: "—"}" + rateText(r.adminclassRankRate),
                    fontSize = 13.sp, color = C.txt2, style = Digits,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text("GPA 与排名读自教务「GPA及排名」", fontSize = 10.sp, color = C.txt3)
        } else {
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
}

private fun rateText(rate: Double?): String =
    if (rate == null) "" else "（前 " + String.format("%.1f", rate) + "%）"

private fun trimZeros(v: Double): String =
    if (v == Math.floor(v)) v.toInt().toString() else v.toString()

private fun trimZerosStr(v: String): String = v.toDoubleOrNull()?.let { trimZeros(it) } ?: v

/**
 * 一门课的**完整明细**（2026-12-28 用户口径：「每门课的详细成绩都要显示」）：
 * 课程名 / 成绩、性质·类别·学分·绩点、课程代码·教学班、修读班级、结课总成绩·是否通过·标注。
 */
@Composable
private fun GradeCard(g: GradeEntry) {
    val failed = g.passed == false
    val pending = g.published == false
    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp)
            .background(C.card, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.name.orEmpty(), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = C.txt,
                modifier = Modifier.weight(1f))
            if (g.stage) {
                Text(
                    "阶段课", fontSize = 10.sp, color = C.violet,
                    modifier = Modifier.background(C.violet.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                when {
                    pending -> "未公布"
                    else -> g.score ?: "—"
                },
                fontSize = if (pending) 12.sp else 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (failed) C.red else C.txt,
                style = Digits,
            )
        }
        val line2 = listOfNotNull(
            g.courseProperty,
            g.courseType,
            g.credits?.let { trimZerosStr(it) + " 学分" },
            g.point?.let { "绩点 $it" },
        ).filter { it.isNotBlank() }
        if (line2.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(line2.joinToString(" · "), fontSize = 12.sp, color = C.txt2)
        }
        val line3 = listOfNotNull(
            g.courseCode?.let { "课程代码 $it" },
            g.lessonCode?.let { "教学班 $it" },
        )
        if (line3.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(line3.joinToString(" · "), fontSize = 11.sp, color = C.txt3)
        }
        g.lessonName?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(2.dp))
            Text("修读班级 $it", fontSize = 11.sp, color = C.txt3)
        }
        val line4 = listOfNotNull(
            g.totalDetail,
            when (g.passed) { true -> "已通过"; false -> "未通过"; null -> null },
            g.note,
        ).filter { it.isNotBlank() }
        if (line4.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(line4.joinToString(" · "), fontSize = 11.sp, color = if (failed) C.red else C.txt3)
        }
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
