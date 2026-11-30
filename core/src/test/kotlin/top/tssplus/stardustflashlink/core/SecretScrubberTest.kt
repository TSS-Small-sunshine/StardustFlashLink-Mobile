package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretScrubberTest {

    @Test
    fun 整条URL被擦成占位符() {
        val text = "无法连接 http://172.16.80.3:801/eportal/portal/login?user_password=abc 超时"
        val out = SecretScrubber.scrub(text)
        assertTrue(out.contains("<url>"))
        assertFalse(out.contains("172.16.80.3"))
        assertFalse(out.contains("abc"))
    }

    @Test
    fun password参数被擦除() {
        val out = SecretScrubber.scrub("GET /x?password=abc123&foo=1")
        assertEquals("GET /x?password=***&foo=1", out)
    }

    @Test
    fun user_password参数保留参数名只擦值() {
        assertEquals("user_password=***", SecretScrubber.scrub("user_password=p%40ss"))
    }

    @Test
    fun upass参数被擦除且大小写不敏感() {
        assertEquals("upass=***", SecretScrubber.scrub("upass=secret"))
        assertEquals("UPASS=***", SecretScrubber.scrub("UPASS=secret"))
    }

    @Test
    fun 正常文本原样返回() {
        val text = "已在线，无需登录（第 3 次检查）"
        assertEquals(text, SecretScrubber.scrub(text))
    }

    @Test
    fun null按空串处理() {
        assertEquals("", SecretScrubber.scrub(null))
    }

    @Test
    fun 换行压缩成空格() {
        assertEquals("a b c", SecretScrubber.scrub("a\nb\r\nc"))
    }

    @Test
    fun 账号打码保留首尾各两位() {
        assertEquals("13*******00", SecretScrubber.maskAccount("13800138000"))
        assertEquals("ab*de", SecretScrubber.maskAccount("abcde"))
    }

    @Test
    fun 短账号整串打码() {
        assertEquals("**", SecretScrubber.maskAccount("ab"))
        assertEquals("***", SecretScrubber.maskAccount("abc"))
        assertEquals("****", SecretScrubber.maskAccount("abcd"))
    }

    @Test
    fun 空账号打码为空串() {
        assertEquals("", SecretScrubber.maskAccount(null))
        assertEquals("", SecretScrubber.maskAccount(""))
        assertEquals("", SecretScrubber.maskAccount("   "))
    }
}

