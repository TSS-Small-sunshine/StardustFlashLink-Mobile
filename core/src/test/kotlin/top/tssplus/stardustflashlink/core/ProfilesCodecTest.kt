package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilesCodecTest {

    private val values = ProfileValues(
        gateway = "172.16.80.3",
        intervalMinutes = 15,
        guardEnabled = true,
        guardSsids = listOf("校园网", "Campus,2F"),
        guardSubnets = listOf("10.12.0.0/16"),
    )

    private val profile = Profile("教室 2 号楼", values, listOf("Campus-WiFi"))

    @Test
    fun 中文名与逗号列表往返() {
        val book = ProfileBook(listOf(profile))
        val decoded = ProfilesCodec.decode(ProfilesCodec.encode(book))
        assertEquals(book.entries, decoded.entries)
    }

    @Test
    fun 空方案集往返() {
        assertEquals("", ProfilesCodec.encode(ProfileBook()))
        assertEquals(0, ProfilesCodec.decode("").size)
        assertEquals(0, ProfilesCodec.decode(null).size)
        assertEquals(0, ProfilesCodec.decode("   ").size)
    }

    @Test
    fun 坏行跳过好行保留() {
        val good = ProfilesCodec.encode(ProfileBook(listOf(profile)))
        val text = "这不是方案\n" + good + "\n只有\t两个\t字段\n\n" + good
        val decoded = ProfilesCodec.decode(text)
        assertEquals(2, decoded.size)
        assertEquals(profile, decoded.entries[0])
    }

    @Test
    fun 字段含特殊字符也往返() {
        val tricky = Profile(
            name = "宿舍 3 号楼",
            values = ProfileValues(
                gateway = "http://gw.example/x?a=1&b=2",
                intervalMinutes = 1440,
                guardEnabled = false,
                guardSsids = listOf("Wi-Fi+50%", "带 空格 和,逗号"),
                guardSubnets = listOf("10.0.0.0/8"),
            ),
            matchSsids = listOf("A&B", "C=D"),
        )
        val book = ProfileBook(listOf(tricky))
        val encoded = ProfilesCodec.encode(book)
        // 值里的换行/TAB 都被百分号编码，所以每条方案仍只占一行
        assertEquals(1, encoded.split("\n").size)
        assertEquals(book.entries, ProfilesCodec.decode(encoded).entries)
    }

    @Test
    fun 守卫开关字段非法则跳过该行() {
        val line = listOf("n", "172.16.80.3", "30", "yes", "", "", "").joinToString("\t")
        assertEquals(0, ProfilesCodec.decode(line).size)
    }

    @Test
    fun 间隔字段非法则跳过该行() {
        val line = listOf("n", "172.16.80.3", "abc", "1", "", "", "").joinToString("\t")
        assertEquals(0, ProfilesCodec.decode(line).size)
    }
}

