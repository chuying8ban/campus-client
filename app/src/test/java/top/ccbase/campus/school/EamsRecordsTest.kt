package top.ccbase.campus.school

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 考试/成绩的归类逻辑。用**真页面的形状**做夹具（表头中文、时间带星期、字段名 camelCase），
 * 因为这套解析的全部风险就在"教务改了列的顺序 / 多了一列" —— 所以专门测换列序。
 */
class EamsRecordsTest {

    @Test
    fun `考试表按表头归类 换列序也不错位`() {
        val harvest = """
        {"exams":{"arrays":[],"tables":[
          {"headers":["考场","课程名称","考试状态","考试时间","考试类型"],
           "rows":[["A301","高等数学","未开始","2027-01-05(Tue) 09:00-11:00","闭卷"]]}
        ]}}
        """.trimIndent()
        val r = parseRecords(harvest)!!
        assertEquals(1, r.exams.size)
        val e = r.exams[0]
        assertEquals("高等数学", e.name)
        assertEquals("A301", e.room)
        assertEquals("2027-01-05(Tue) 09:00-11:00", e.time)
        assertEquals("闭卷", e.type)
        assertEquals(LocalDate.of(2027, 1, 5), e.date)
    }

    @Test
    fun `内联 var 数组也能归类`() {
        val harvest = """
        {"exams":{"arrays":[{"name":"studentExamList","rows":[
          {"courseName":"大学物理","examTime":"2027-01-08(Thu) 14:00-16:00","room":"B204","examTypeName":"闭卷"},
          {"courseName":"大学物理","examTime":"2027-01-08(Thu) 14:00-16:00","room":"B204","examTypeName":"闭卷"}
        ]}],"tables":[]}}
        """.trimIndent()
        val r = parseRecords(harvest)!!
        // 同一条重复出现（两个数组都含它）→ 去重
        assertEquals(1, r.exams.size)
        assertEquals("B204", r.exams[0].room)
    }

    @Test
    fun `成绩表算出平均绩点与已修学分`() {
        val harvest = """
        {"grades":{"arrays":[],"tables":[
          {"headers":["课程名称","学分","绩点","成绩"],
           "rows":[["高等数学","5","3.7","88"],["大学英语","3","4.0","92"],["体育","1","--","通过"]]}
        ]}}
        """.trimIndent()
        val r = parseRecords(harvest)!!
        assertEquals(3, r.grades.size)
        // 三门都有学分 → 5+3+1
        assertEquals(9.0, r.totalCredits, 0.001)
        // 只有两门有绩点 → (3.7+4.0)/2，`--` 不参与
        assertEquals(3.85, r.averagePoint!!, 0.001)
        assertEquals("通过", r.grades.first { it.name == "体育" }.score)
    }

    @Test
    fun `空数据返回 null —— 空不等于出错 但也不许当成一份空快照存起来`() {
        assertNull(parseRecords(null))
        assertNull(parseRecords(""))
        assertNull(parseRecords("null"))
        assertNull(parseRecords("""{"exams":{"arrays":[],"tables":[]},"grades":{"arrays":[],"tables":[]}}"""))
        // 页面结构变了、根本不是 JSON → 也不能崩
        assertNull(parseRecords("<html>502 Bad Gateway</html>"))
    }

    @Test
    fun `下一场考试跳过已经过去的`() {
        val r = EamsRecords(
            exams = listOf(
                ExamEntry(name = "过去的", time = "2026-01-05 09:00"),
                ExamEntry(name = "下周", time = "2026-10-25(日) 09:00"),
                ExamEntry(name = "更远", time = "2026-12-01 09:00"),
            ),
        )
        val next = r.nextExam(LocalDate.of(2026, 10, 18))!!
        assertEquals("下周", next.name)
        assertEquals(7L, next.daysFrom(LocalDate.of(2026, 10, 18)))
    }

    @Test
    fun `日期解析认三种格式 认不出就不猜`() {
        assertEquals(LocalDate.of(2027, 1, 5), parseDate("2027-01-05(Tue) 09:00-11:00"))
        assertEquals(LocalDate.of(2027, 1, 5), parseDate("2027/1/5 09:00"))
        assertEquals(LocalDate.of(2027, 1, 5), parseDate("2027年1月5日"))
        assertNull(parseDate("待定"))
        assertNull(parseDate(null))
        // 月份/日期非法 → null，不是抛异常
        assertNull(parseDate("2027-13-45"))
    }

    @Test
    fun `成绩单 JSON 的每门课明细都映射出来`() {
        // 夹具形状来自 2026-12-28 真账号抓到的 /for-std/grade/sheet/info/<sid> 响应
        val harvest = """
        {"grades":{"arrays":[{"name":"studentStageGrades","rows":[
          {"courseName":"形势与政策","credits":2.0,"gp":4.2,"gaGrade":"92","courseCode":"100844X015",
           "courseProperty":"必修","courseType":"理论课（不含实践）","lessonCode":"100844X015.12",
           "lessonName":"计算机类26-[6-7]班","passed":true,"published":true,"semesterId":82,
           "semesterName":"2026-2027学年秋季学期","gradeTotalDetail":"结课总成绩:92"}
        ]}],"tables":[]},
         "gradeInfo":{"semesterId2studentGrades":{"82":[
          {"id":1353856,"semesterId":82,"semesterName":"2026-2027学年秋季学期","courseCode":"160844M010",
           "courseName":"中华民族共同体概论","lessonCode":"160844M010.03","lessonName":"计算机类26-[4-6]班",
           "credits":3.0,"courseType":"理论课（含实践）","courseProperty":"必修","gaGrade":"90",
           "passed":true,"gp":4,"gradeTotalDetail":"结课总成绩:90","published":true,"fillAGrace":null},
          {"id":1369713,"courseCode":"160844X002","courseName":"思想道德与法治社会实践","lessonCode":"160844X002.18",
           "lessonName":"计算机类26-[4-6]班","credits":1.0,"courseType":"集中性实践环节","courseProperty":"必修",
           "gaGrade":"通过","passed":true,"gp":null,"gradeTotalDetail":"结课总成绩:通过","published":true,
           "semesterId":82,"semesterName":"2026-2027学年秋季学期"}
        ]}},
         "gpaRank":{"gpa":3.52,"rank":170,"majorStdCount":235,"rankRate":72.34,
                    "adminclassRank":13,"adminclassStdCount":31,"adminclassRankRate":41.94}}
        """.trimIndent()
        val r = parseRecords(harvest)!!
        // 4 条明细没有重复名字 + 1 条阶段课
        assertEquals(3, r.grades.size)
        val a = r.grades.first { it.name == "中华民族共同体概论" }
        assertEquals("90", a.score)
        assertEquals("4", a.point)
        assertEquals("3.0", a.credits)
        assertEquals("160844M010", a.courseCode)
        assertEquals("必修", a.courseProperty)
        assertEquals("理论课（含实践）", a.courseType)
        assertEquals("160844M010.03", a.lessonCode)
        assertEquals("计算机类26-[4-6]班", a.lessonName)
        assertEquals(true, a.passed)
        assertEquals(true, a.published)
        assertEquals(82, a.semesterId)
        assertEquals("2026-2027学年秋季学期", a.semesterName)
        assertEquals("结课总成绩:90", a.totalDetail)
        assertNull(a.note)
        // 通过/不通过类课程：score 是文字、绩点为 null，不崩也不瞎猜
        val b = r.grades.first { it.name == "思想道德与法治社会实践" }
        assertEquals("通过", b.score)
        assertNull(b.point)
        // 阶段课带标记
        val s = r.grades.first { it.name == "形势与政策" }
        assertTrue(s.stage)
        // GPA 与排名
        val g = r.gpaRank!!
        assertEquals(3.52, g.gpa!!, 0.001)
        assertEquals(170, g.rank)
        assertEquals(235, g.majorStdCount)
        assertEquals(13, g.adminclassRank)
        assertEquals(31, g.adminclassStdCount)
    }

    @Test
    fun `未公布的课标成未公布 不能当成0分`() {
        val harvest = """
        {"gradeInfo":{"semesterId2studentGrades":{"82":[
          {"courseName":"大学物理","credits":4.0,"gp":null,"gaGrade":null,"published":false,"passed":false,
           "semesterId":82,"semesterName":"2026-2027学年秋季学期"}
        ]}}}
        """.trimIndent()
        val r = parseRecords(harvest)!!
        val c = r.grades[0]
        assertEquals(false, c.published)
        assertNull(c.score)
        assertEquals(false, c.passed)
        // 没有 gpaRank 字段也能解析
        assertNull(r.gpaRank)
    }

    @Test
    fun `多学期按学期分组且老 harvest 仍然兼容`() {
        val harvest = """
        {"gradeInfo":{"semesterId2studentGrades":{
          "83":[{"courseName":"线性代数","credits":3.0,"gp":3.0,"gaGrade":"80","published":true,
                 "semesterId":83,"semesterName":"2026-2027学年春季学期"}],
          "82":[{"courseName":"高等数学","credits":5.0,"gp":3.7,"gaGrade":"88","published":true,
                 "semesterId":82,"semesterName":"2026-2027学年秋季学期"}]
        }}}
        """.trimIndent()
        val r = parseRecords(harvest)!!
        assertEquals(2, r.grades.size)
        // 学期 id 小的排前面
        assertEquals("高等数学", r.grades[0].name)
        assertEquals("线性代数", r.grades[1].name)
        assertEquals(8.0, r.totalCredits, 0.001)
        // 没有 gradeInfo 的老 harvest（表格路径）照样能解析
        val old = parseRecords("""{"grades":{"arrays":[],"tables":[
          {"headers":["课程名称","学分","绩点","成绩"],"rows":[["大学英语","3","4.0","92"]]}]}}""")!!
        assertEquals("大学英语", old.grades[0].name)
        assertEquals("92", old.grades[0].score)
    }

    @Test
    fun `页面内联的单引号 JS 数组能转成合法 JSON 并解析`() {
        val raw = """[{'bizTypeId':2,'courseName':'\u5F62\u52BF\u4E0E\u653F\u7B56','gradeDetail':'<span class=\"subGradeProcess\" data-lessonId=1366520><\/span>','credits':2.0,'gp':4.2,'gaGrade':'92','passed':true,'published':true,'semesterId':82,'semesterName':'2026-2027学年秋季学期'}]"""
        val json = jsLiteralToJson(raw)!!
        val r = parseRecords("""{"grades":{"arrays":[{"name":"studentStageGrades","rows":$json}],"tables":[]}}""")!!
        val g = r.grades.single()
        assertEquals("形势与政策", g.name)
        assertEquals("92", g.score)
        assertEquals("4.2", g.point)
        assertTrue(g.stage)
        // 转不了的输入返回 null，不把半截垃圾交给解析器
        assertNull(jsLiteralToJson("[{'a':'x"))
        assertNull(jsLiteralToJson("[{'a':'line1\nline2'}]"))
    }

    @Test
    fun `没名字的行直接丢掉 不塞空行`() {
        val harvest = """{"exams":{"arrays":[{"rows":[{"room":"A101"}]}],"tables":[]}}"""
        assertNull(parseRecords(harvest))
    }
}
