package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun 运营商后缀随方案往返() {
        val dorm = profile.copy(values = values.copy(suffix = "@yd"))
        val book = ProfileBook(listOf(dorm))
        val decoded = ProfilesCodec.decode(ProfilesCodec.encode(book))
        assertEquals(book.entries, decoded.entries)
        assertEquals("@yd", decoded.entries[0].values.suffix)
    }

    @Test
    fun 旧格式少一列时后缀当空串() {
        // 2.0.2.0 之前是 7 列（无 suffix）：名字、网关、间隔、守卫开关、守卫 SSID、守卫网段、匹配 SSID
        val oldLine = listOf("旧方案", "172.16.80.3", "15", "1", "Campus", "10.12.0.0%2F16", "Dorm")
            .joinToString("\t")
        val decoded = ProfilesCodec.decode(oldLine)
        assertEquals(1, decoded.size)

        val profile = decoded.entries[0]
        assertEquals("旧方案", profile.name)
        assertEquals("172.16.80.3", profile.values.gateway)
        assertEquals("", profile.values.suffix)
        assertEquals(15, profile.values.intervalMinutes)
        assertTrue(profile.values.guardEnabled)
        assertEquals(listOf("Campus"), profile.values.guardSsids)
        assertEquals(listOf("10.12.0.0/16"), profile.values.guardSubnets)
        assertEquals(listOf("Dorm"), profile.matchSsids)
    }

    @Test
    fun 非法后缀降级为空串() {
        // 新格式 8 列，第 3 列写非法后缀：解码保留方案，但后缀归一为空
        val badSuffix = listOf("新方案", "172.16.80.3", "@xx", "15", "1", "", "", "").joinToString("\t")
        val decoded = ProfilesCodec.decode(badSuffix)
        assertEquals(1, decoded.size)
        assertEquals("", decoded.entries[0].values.suffix)
        assertEquals(15, decoded.entries[0].values.intervalMinutes)
    }
}

