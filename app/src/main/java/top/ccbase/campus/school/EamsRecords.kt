package top.ccbase.campus.school

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.data.local.Meta

/**
 * 教务的「考试信息」与「学生成绩单」。
 *
 * 这两页是**服务端渲染的 HTML / 内联 var 数组**，没有正经 JSON 接口（2026-10-18 实测），
 * 所以取数分两段：
 *   ① WebView 里 `ShuweiExtraction.recordsScript` 把每页的**内联数组**和**表格**都抠出来，
 *      原样交成一份 harvest JSON（不认识字段，只负责搬运）；
 *   ② 这里按字段名/表头做归类（[parse]），这样教务改字段顺序、加列都不至于全废。
 *
 * 新生账号现在两边都是空的（没考试、没成绩），**空 ≠ 出错**：空就显示"还没有"，
 * 而不是显示一张空白卡片让人以为坏了。这条在测试里钉死了。
 */
@Serializable
data class ExamEntry(
    val name: String? = null,
    val time: String? = null,
    val room: String? = null,
    val type: String? = null,
    val status: String? = null,
) {
    /** 从 `2027-01-05(Tue) 09:00-11:00` 里取日期；取不到就 null（不猜）。 */
    val date: LocalDate?
        get() = parseDate(time)

    fun daysFrom(today: LocalDate): Long? = date?.let { ChronoUnit.DAYS.between(today, it) }
}

@Serializable
data class GradeEntry(
    val name: String? = null,
    val credits: String? = null,
    val point: String? = null,
    val score: String? = null,
    // —— 3.5.3 起：成绩单 JSON（grade/sheet/info 与 studentStageGrades）里的明细字段 ——
    // 以前只映射了上面 4 列，课程代码/性质/类别/教学班/是否通过全被丢掉了。
    val courseCode: String? = null,
    val courseProperty: String? = null,   // 必修 / 选修
    val courseType: String? = null,       // 理论课（含实践）/ 集中性实践环节 …
    val lessonCode: String? = null,
    val lessonName: String? = null,       // 教学班（如「计算机类26-[4-6]班」）
    val passed: Boolean? = null,
    val published: Boolean? = null,       // false = 成绩还没公布
    val semesterId: Int? = null,
    val semesterName: String? = null,
    val totalDetail: String? = null,      // 教务给的原文，如「结课总成绩:90」
    val note: String? = null,             // fillAGrace：缓考等成绩标注
    val stage: Boolean = false,           // 阶段课（成绩单页的「阶段课成绩」）
)

/** 教务「GPA 及排名」（`/for-std/grade/sheet/get-gpa-rank-by-std/<studentId>`）。 */
@Serializable
data class GpaRank(
    val gpa: Double? = null,
    val rank: Int? = null,                // 专业排名
    val majorStdCount: Int? = null,
    val rankRate: Double? = null,         // 教务给的百分比（前 N%）
    val adminclassRank: Int? = null,      // 班级排名
    val adminclassStdCount: Int? = null,
    val adminclassRankRate: Double? = null,
)

@Serializable
data class EamsRecords(
    val exams: List<ExamEntry> = emptyList(),
    val grades: List<GradeEntry> = emptyList(),
    val gpaRank: GpaRank? = null,
) {
    val isEmpty: Boolean get() = exams.isEmpty() && grades.isEmpty() && gpaRank?.gpa == null

    /** 未加权 GPA（有绩点的课才算）—— 教务自己的"GPA及排名"要另一条接口，这里只给本地估算。 */
    val averagePoint: Double?
        get() {
            val pts = grades.mapNotNull { it.point?.toDoubleOrNull() }
            return if (pts.isEmpty()) null else pts.average()
        }

    val totalCredits: Double
        get() = grades.mapNotNull { it.credits?.toDoubleOrNull() }.sum()

    /** 下一场还没过去的考试（按日期升序）。 */
    fun nextExam(today: LocalDate): ExamEntry? =
        exams.filter { e -> e.date?.let { !it.isBefore(today) } == true }
            .minByOrNull { e -> e.date!! }
}

internal fun parseDate(raw: String?): LocalDate? {
    val s = raw.orEmpty()
    val m1 = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""").find(s)
    val m2 = Regex("""(\d{4})/(\d{1,2})/(\d{1,2})""").find(s)
    val m3 = Regex("""(\d{4})年(\d{1,2})月(\d{1,2})日""").find(s)
    val m = m1 ?: m2 ?: m3 ?: return null
    val (y, mo, d) = m.destructured
    return runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }.getOrNull()
}

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

private fun JsonObject.str(vararg keys: String): String? {
    for (k in keys) {
        val v = this[k] ?: continue
        val text = when (v) {
            is JsonPrimitive -> v.content
            is JsonObject -> (v["nameZh"] as? JsonPrimitive)?.content
                ?: (v["name"] as? JsonPrimitive)?.content
                ?: (v["value"] as? JsonPrimitive)?.content
            else -> null
        }?.trim()
        if (!text.isNullOrEmpty() && text != "--" && text != "—" && text != "null") return text
    }
    return null
}

/**
 * harvest JSON → 模型。**纯函数**，喂假数据就能验：
 *
 *  - `arrays`：教务内联的 `var studentExamList = [...]` 之类，按字段名归类；
 *  - `tables`：页面直接渲染出来的表格，按**表头位置**归类（列顺序变了也不会错位）。
 */
fun parseRecords(harvest: String?): EamsRecords? {
    val text = harvest?.trim().orEmpty()
    if (text.isEmpty() || text == "null") return null
    val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null

    val exams = rowsOf(root["exams"])
        .mapNotNull { row ->
            val name = row.str("courseName", "course", "name", "courseNameZh")
            if (name == null) return@mapNotNull null
            ExamEntry(
                name = name,
                time = row.str("examTime", "time", "startTime", "examDate", "beginTime"),
                room = row.str("room", "examRoom", "place", "classroom", "roomName"),
                type = row.str("examType", "type", "examTypeName"),
                status = row.str("status", "examStatus", "statusName"),
            )
        }
        .distinctBy { listOf(it.name, it.time, it.room).joinToString("|") }
        .sortedWith(compareBy({ it.date ?: LocalDate.MAX }, { it.time.orEmpty() }))

    // 成绩：优先用 grade/sheet/info 的 JSON（全字段：课程代码/性质/类别/教学班/学分/绩点/总评/通过否），
    // 没有它（老 harvest / 接口抽风）才退回「页面数组 + 表格」的老路。
    val detailed = parseGradeInfo(root["gradeInfo"] as? JsonObject)
    val stage = stageGrades(root["grades"])
    val legacy = rowsOf(root["grades"], skipArrays = setOf("studentStageGrades"))
        .mapNotNull { row -> gradeFrom(row) }
    val grades = ((if (detailed.isNotEmpty()) detailed else legacy) + stage)
        .distinctBy { listOf(it.name, it.semesterId, it.lessonCode, it.courseCode) }
        .sortedBy { it.semesterId ?: Int.MAX_VALUE }

    val gpa = parseGpaRank(root["gpaRank"] as? JsonObject)

    if (exams.isEmpty() && grades.isEmpty() && gpa?.gpa == null) return null
    return EamsRecords(exams = exams, grades = grades, gpaRank = gpa)
}

/** 把一行（JSON 对象）按字段名映射成 [GradeEntry]；名字都没有的行不要。 */
private fun gradeFrom(row: JsonObject, semiKey: String? = null, stage: Boolean = false): GradeEntry? {
    val name = row.str("courseName", "course", "name", "courseNameZh") ?: return null
    return GradeEntry(
        name = name,
        credits = row.str("credits", "credit", "courseCredits"),
        point = row.str("gp", "gradePoint", "point", "gpa"),
        score = row.str("gaGrade", "score", "grade", "finalScore", "totalScore"),
        courseCode = row.str("courseCode"),
        courseProperty = row.str("courseProperty"),
        courseType = row.str("courseType"),
        lessonCode = row.str("lessonCode"),
        lessonName = row.str("lessonName"),
        passed = row.bool("passed"),
        published = row.bool("published"),
        semesterId = row.str("semesterId")?.toIntOrNull() ?: semiKey?.toIntOrNull(),
        semesterName = row.str("semesterName"),
        totalDetail = row.str("gradeTotalDetail"),
        note = row.str("fillAGrace"),
        stage = stage,
    )
}

/**
 * 成绩单 JSON：`{"semesterId2studentGrades":{"82":[{...课程...}, …]}, …}`。
 * 映射键是学期 id（字符串），没学期 id 的条目才退回键本身。
 */
private fun parseGradeInfo(info: JsonObject?): List<GradeEntry> {
    val map = info?.get("semesterId2studentGrades") as? JsonObject ?: return emptyList()
    val out = ArrayList<GradeEntry>()
    for ((semId, arrEl) in map) {
        val arr = arrEl as? JsonArray ?: continue
        arr.forEach { el ->
            val row = el as? JsonObject ?: return@forEach
            gradeFrom(row, semiKey = semId)?.let { out.add(it) }
        }
    }
    return out
}

/** 阶段课成绩（成绩单页内联的 `var studentStageGrades = [...]`，JS 单引号字面量）。 */
private fun stageGrades(page: JsonElement?): List<GradeEntry> {
    val obj = page as? JsonObject ?: return emptyList()
    val out = ArrayList<GradeEntry>()
    (obj["arrays"] as? JsonArray)?.forEach { el ->
        val arr = el as? JsonObject ?: return@forEach
        if ((arr["name"] as? JsonPrimitive)?.content != "studentStageGrades") return@forEach
        (arr["rows"] as? JsonArray)?.forEach { r ->
            (r as? JsonObject)?.let { gradeFrom(it, stage = true) }?.let { out.add(it) }
        }
    }
    return out
}

private fun parseGpaRank(o: JsonObject?): GpaRank? {
    if (o == null) return null
    fun d(k: String) = (o[k] as? JsonPrimitive)?.content?.toDoubleOrNull()
    fun i(k: String) = (o[k] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toInt()
    val r = GpaRank(
        gpa = d("gpa"),
        rank = i("rank"),
        majorStdCount = i("majorStdCount"),
        rankRate = d("rankRate"),
        adminclassRank = i("adminclassRank"),
        adminclassStdCount = i("adminclassStdCount"),
        adminclassRankRate = d("adminclassRankRate"),
    )
    return if (r.gpa == null && r.rank == null && r.adminclassRank == null) null else r
}

private fun JsonObject.bool(vararg keys: String): Boolean? {
    for (k in keys) {
        val s = (this[k] as? JsonPrimitive)?.content?.trim()?.lowercase() ?: continue
        if (s == "true" || s == "1") return true
        if (s == "false" || s == "0") return false
    }
    return null
}

/**
 * 把学校页面内联的 JS 数组字面量（单引号字符串、`\'` 转义）改成合法 JSON 文本。
 *
 * 为什么要它：成绩单页的 `var studentStageGrades = [{...}]` 是 JS 字面量不是 JSON
 * （JSON.parse 会失败），而长期登录那条自动核对链路走纯 HTTP、没有 WebView 的 JS 引擎可用。
 * 转不了就返回 null —— 调用方当"这块没取到"，绝不把半截垃圾交给解析器。
 */
internal fun jsLiteralToJson(raw: String): String? {
    val sb = StringBuilder(raw.length + 16)
    var i = 0
    var quote: Char? = null
    while (i < raw.length) {
        val c = raw[i]
        if (quote == null) {
            if (c == '\'' || c == '"') { quote = c; sb.append('"') } else sb.append(c)
            i++
            continue
        }
        if (c == '\\' && i + 1 < raw.length) {
            val n = raw[i + 1]
            // JS 单引号串里的 \' 在 JSON 里不需要转义；其余转义（\" \/ \uXXXX …）JSON 都认
            if (n == '\'') sb.append('\'') else sb.append('\\').append(n)
            i += 2
            continue
        }
        if (c == quote) { sb.append('"'); quote = null; i++; continue }
        if (c == '"') { sb.append("\\\""); i++; continue }
        if (c == '\n' || c == '\r') return null
        sb.append(c)
        i++
    }
    if (quote != null) return null
    return sb.toString()
}

/** 一页 harvest 里的所有"行"，数组对象与表格行统一成 Map。 */
private fun rowsOf(page: JsonElement?, skipArrays: Set<String> = emptySet()): List<JsonObject> {
    val obj = page as? JsonObject ?: return emptyList()
    val out = ArrayList<JsonObject>()

    (obj["arrays"] as? JsonArray)?.forEach { el ->
        val o = el as? JsonObject ?: return@forEach
        if ((o["name"] as? JsonPrimitive)?.content in skipArrays) return@forEach
        val arr = o["rows"] as? JsonArray ?: return@forEach
        arr.forEach { r -> (r as? JsonObject)?.let { out.add(it) } }
    }

    (obj["tables"] as? JsonArray)?.forEach { el ->
        val t = el as? JsonObject ?: return@forEach
        val headers = (t["headers"] as? JsonArray)?.map { (it as? JsonPrimitive)?.content.orEmpty() }.orEmpty()
        val rows = t["rows"] as? JsonArray ?: return@forEach
        rows.forEach { r ->
            val cells = (r as? JsonArray)?.map { (it as? JsonPrimitive)?.content.orEmpty() }.orEmpty()
            if (cells.isEmpty()) return@forEach
            val m = LinkedHashMap<String, JsonPrimitive>()
            headers.forEachIndexed { i, h ->
                val key = HEADER_KEYS[h] ?: return@forEachIndexed
                val v = cells.getOrNull(i)?.trim().orEmpty()
                if (v.isNotEmpty()) m[key] = JsonPrimitive(v)
            }
            if (m.isNotEmpty()) out.add(JsonObject(m))
        }
    }
    return out
}

/** 表头 → 字段名。只收录**认得**的表头（多出来的列直接忽略，不塞垃圾）。 */
private val HEADER_KEYS = mapOf(
    "课程名称" to "courseName",
    "课程代码" to "courseCode",
    "考试时间" to "examTime",
    "考场" to "room",
    "考试类型" to "examType",
    "考试状态" to "status",
    "学分" to "credits",
    "绩点" to "gradePoint",
    "成绩" to "score",
    "总成绩" to "totalScore",
)

/**
 * 考试/成绩的本机缓存。和学籍卡片一样：只在 `meta` 表、只在这台手机上。
 * **取不到不覆盖**上一份 —— 教务偶发 500（`/student/notice` 就是长期 500）时，
 * 不能把用户上次看到的考试安排擦掉。
 */
object SchoolRecordsCache {
    const val K = "eams_records"
    const val K_AT = "eams_records_at"

    suspend fun load(db: CampusDb): EamsRecords? =
        runCatching { json.decodeFromString(EamsRecords.serializer(), db.dao().metaGet(K).orEmpty()) }
            .getOrNull()?.takeUnless { it.isEmpty }

    suspend fun updatedAt(db: CampusDb): String? = db.dao().metaGet(K_AT)

    suspend fun save(db: CampusDb, raw: String?, at: LocalDate = LocalDate.now()): Boolean {
        val parsed = parseRecords(raw) ?: return false
        db.dao().metaPut(Meta(K, json.encodeToString(EamsRecords.serializer(), parsed)))
        db.dao().metaPut(Meta(K_AT, at.toString()))
        return true
    }
}
