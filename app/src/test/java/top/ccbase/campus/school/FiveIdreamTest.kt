package top.ccbase.campus.school

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 到梦空间协议（与 python 参考实现同向量）：
 *  signToken / DES 密码 / fastJson / makeD 形状 / 响应解析。
 */
class FiveIdreamTest {

    @Test
    fun `signToken 与 python 参考实现同向量`() {
        val base = linkedMapOf(
            "uid" to "",
            "token" to "",
            "account" to "13800000000",
            "pwd" to "ABCDEF",
            "version" to "5.0.0",
        )
        assertEquals("8F4B84BEEA6D4843666CCCE4489DD866", FiveIdream.signToken(base))
        val p = linkedMapOf(
            "uid" to "123", "token" to "tok", "version" to "5.0.0",
            "page" to "1", "timestamp" to "1767000000000",
        )
        assertEquals(
            "{\"page\":\"1\",\"timestamp\":\"1767000000000\",\"token\":\"tok\",\"uid\":\"123\",\"version\":\"5.0.0\"}",
            FiveIdream.fastJson(p),
        )
        assertEquals("3BF80C6ED4D0804B081F665FB63BF3B4", FiveIdream.signToken(p))
    }

    @Test
    fun `密码 DES 加密与 python 同向量`() {
        assertEquals("E557C3302B71260FACC8E8C1E0FE8D72", FiveIdream.desPwd("Test1234"))
    }

    @Test
    fun `makeD 产出带空格的 base64 且可解出段结构`() {
        val d = FiveIdream.makeD(linkedMapOf("a" to "1"))
        assertTrue("要有 60 字符分段空格", d.contains(" "))
        val compact = d.replace(" ", "")
        val outer = java.util.Base64.getDecoder().decode(compact).toString(Charsets.US_ASCII)
        assertTrue("段0==段1 结构", outer.contains("=="))
    }

    @Test
    fun `解析我的页与活动列表`() {
        val j = Json { isLenient = true; ignoreUnknownKeys = true }
        val home = FiveIdream.parseHomepage(j.parseToJsonElement(
            """{"name":"陈诚","cardName":"认证在校生","schoolRank":"6607","practiceNumber":"2.8",
               "accountList":[
                 {"accountTypeSchoolName":"积分","accountMoney":"15.50"},
                 {"accountTypeSchoolName":"诚信","accountMoney":"100"},
                 {"accountTypeSchoolName":"称号","accountMoney":"1"},
                 {"accountTypeSchoolName":"证书","accountMoney":"0"}
               ]}"""
        ))
        assertEquals("陈诚", home.name)
        assertEquals("认证在校生", home.cardName)
        assertEquals("6607", home.schoolRank)
        assertEquals(4, home.accounts.size)
        assertEquals("15.50", home.accounts[0].value)
        assertEquals("积分", home.accounts[0].label)

        val acts = FiveIdream.parseActivities(j.parseToJsonElement(
            """{"list":[{"name":"绿书签行动海报设计征集活动","status":"6","statusText":"已结束",
                        "activitytime":"2026.12.21 至 2026.12.22","catalog2name":"人文艺术类文化活动",
                        "activityId":"17559682"},{"statusText":"无名字应丢"}]}"""
        ))
        assertEquals(1, acts.size)
        assertEquals("绿书签行动海报设计征集活动", acts[0].name)
        assertEquals("已结束", acts[0].statusText)
        assertEquals("17559682", acts[0].aid)
    }
}
