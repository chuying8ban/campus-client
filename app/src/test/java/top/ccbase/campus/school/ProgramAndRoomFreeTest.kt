package top.ccbase.campus.school

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.4.90 两个新数据源：培养方案学分进度（SchoolProgram）与空教室（RoomFree）的纯逻辑。
 * 数据样本取自 2026-12-25 对教务真接口的实测返回，字段名/嵌套不要改。
 */
class ProgramAndRoomFreeTest {

    @Test
    fun 培养方案数字按教务口径解析并且还差等于要求减已通过() {
        val raw = """{"passedCredits":4,"takingCredits":26,"failedCredits":153.0,"recognizedCredits":0,"requireCredits":157}"""
        val p = parseProgram(raw)
        assertNotNull(p)
        assertEquals(157.0, p!!.requireCredits!!, 0.001)
        assertEquals(4.0, p.passedCredits!!, 0.001)
        assertEquals(26.0, p.takingCredits!!, 0.001)
        assertEquals(153.0, p.failedCredits!!, 0.001)
        assertEquals(153.0, p.remainingCredits!!, 0.001)
        // 没拿到要求学分时不算「还差」——不能拿 0 冒充
        assertNull(parseProgram("""{"passedCredits":4}""")!!.remainingCredits)
    }

    @Test
    fun 培养方案空数据与坏数据都不产生卡片() {
        assertNull(parseProgram(null))
        assertNull(parseProgram(""))
        assertNull(parseProgram("null"))
        assertNull(parseProgram("not json"))
        assertNull(parseProgram("{}"))
    }

    @Test
    fun 空教室解析出名字_楼栋_类型_座位数() {
        val raw = """{"roomList":[{"id":260,"nameZh":"C4楼105","code":"C4-105","building":{"id":16,"nameZh":"C4公共教学楼"},"roomType":{"id":2,"nameZh":"多媒体教室"},"floor":0,"seatsForLesson":140,"remark":null},{"id":364,"nameZh":"C4楼106","building":{"id":16,"nameZh":"C4公共教学楼"},"roomType":{"id":2,"nameZh":"多媒体教室"},"floor":1,"seatsForLesson":120}]}"""
        val rooms = RoomFree.parse(raw)
        assertEquals(2, rooms.size)
        assertEquals("C4楼105", rooms[0].name)
        assertEquals("C4公共教学楼", rooms[0].building)
        assertEquals("多媒体教室", rooms[0].roomType)
        assertEquals(140, rooms[0].seats)
        assertEquals(1, rooms[1].floor)
        // 坏数据/空表：空表，不抛
        assertTrue(RoomFree.parse("{}").isEmpty())
        assertTrue(RoomFree.parse("").isEmpty())
        assertTrue(RoomFree.parse("oops").isEmpty())
    }

    @Test
    fun 空教室请求体带周次_星期_节次_校区() {
        val body = RoomFree.bodyJson(17, 5, listOf("1", "2"))
        assertTrue(body.contains("\"campusId\":1"))
        assertTrue(body.contains("\"weeks\":[\"17\"]"))
        assertTrue(body.contains("\"weekdays\":[\"5\"]"))
        assertTrue(body.contains("\"units\":[\"1\",\"2\"]"))
        assertTrue(body.contains("\"hasDataPermission\":false"))
    }

    @Test
    fun 节次分组照教务实测_上午1到5_下午6到9_晚上10到12() {
        assertEquals(listOf("1", "2", "3", "4", "5"), RoomFree.MORNING)
        assertEquals(listOf("6", "7", "8", "9"), RoomFree.AFTERNOON)
        assertEquals(listOf("10", "11", "12"), RoomFree.EVENING)
        assertEquals(12, RoomFree.ALL.size)
    }
}
