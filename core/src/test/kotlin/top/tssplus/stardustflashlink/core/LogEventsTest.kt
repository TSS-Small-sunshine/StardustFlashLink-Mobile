package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class LogEventsTest {

    /** 整秒基准：行格式只到秒，整秒才能 format/parse 往返无误差。 */
    private val base = 1_700_000_000_000L

    /** 测试里独立算一遍时间戳，避免用被测代码给自己做期望值。 */
    private fun ts(at: Long): String = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        .format(LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()))

    @Test
    fun 新格式带tag逐字往返() {
        val text = "在线探测：可达 online=true（23ms）"
        val line = LogEvents.format(base, "INFO", "NET", text)
        assertEquals("[" + ts(base) + "] [INFO] [NET] " + text, line)
    }

    @Test
    fun 新格式解析出tag_text与时间() {
        val text = "在线探测：可达 online=true（23ms）"
        val event = LogEvents.parse(LogEvents.format(base, "INFO", "NET", text))
        assertEquals(LogEvent(base, "INFO", "NET", text), event)
    }

    @Test
    fun 旧格式仍可解析且tag为空() {
        val line = LogEvents.format(base, "WARN", "老格式文本")
        assertEquals("[" + ts(base) + "] [WARN] 老格式文本", line)
        val event = LogEvents.parse(line)
        assertEquals(LogEvent(base, "WARN", "", "老格式文本"), event)
    }

    @Test
    fun 空tag退化成旧格式() {
        assertEquals(LogEvents.format(base, "INFO", "x"), LogEvents.format(base, "INFO", "", "x"))
        assertEquals(LogEvents.format(base, "INFO", "x"), LogEvents.format(base, "INFO", "   ", "x"))
    }

    @Test
    fun 中文tag原样保留() {
        val line = LogEvents.format(base, "INFO", "网络", "x")
        assertTrue(line.contains(" [网络] "))
        assertEquals("网络", LogEvents.parse(line)?.tag)
    }

    @Test
    fun tag里的方括号被清理以免撑坏行格式() {
        val line = LogEvents.format(base, "INFO", "网[络]", "x")
        assertFalse(line.contains("[["))
        val event = LogEvents.parse(line)
        assertEquals("网络", event?.tag)
        assertEquals("x", event?.text)
    }

    @Test
    fun text里的换行被压平() {
        val line = LogEvents.format(base, "ERROR", "SERVICE", "第一行\n第二行")
        assertFalse(line.contains("\n"))
        assertEquals("第一行 第二行", LogEvents.parse(line)?.text)
    }

    @Test
    fun 正文里的方括号不影响解析() {
        val line = LogEvents.format(base, "INFO", "NET", "[链接] 探测完成")
        assertEquals("[链接] 探测完成", LogEvents.parse(line)?.text)
    }

    @Test
    fun level大小写原样返回() {
        val event = LogEvents.parse("[" + ts(base) + "] [info] [net] hi")
        assertEquals("info", event?.level)
        assertEquals("net", event?.tag)
        assertEquals("hi", event?.text)
        assertEquals("WARN", LogEvents.parse("[" + ts(base) + "] [WARN] x")?.level)
    }

    @Test
    fun 非法行返回null() {
        assertNull(LogEvents.parse(null))
        assertNull(LogEvents.parse(""))
        assertNull(LogEvents.parse("随便一行"))
        assertNull(LogEvents.parse("[" + ts(base) + "]"))
        assertNull(LogEvents.parse("[" + ts(base) + "] [INFO]"))
        assertNull(LogEvents.parse("[2026-13-01 22:00:00] [INFO] x"))
        assertNull(LogEvents.parse("[" + ts(base) + "]  [INFO] x"))
    }
}
