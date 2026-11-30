package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesTest {

    private val values = ProfileValues(
        gateway = "172.16.80.3",
        intervalMinutes = 15,
        guardEnabled = true,
        guardSsids = listOf("Campus"),
        guardSubnets = listOf("10.12.0.0/16"),
    )

    @Test
    fun 新建方案() {
        val result = ProfileBook().upsert("教室", values, emptyList())
        assertTrue(result.errors.isEmpty())
        assertEquals(1, result.book.size)
        assertEquals("教室", result.book.entries[0].name)
        assertEquals(values, result.book.entries[0].values)
        assertFalse(result.book.entries[0].isAuto)
    }

    @Test
    fun 方案名去首尾空白并压内部空白() {
        val result = ProfileBook().upsert("  教室   2 号楼  ", values, emptyList())
        assertTrue(result.errors.isEmpty())
        assertEquals("教室 2 号楼", result.book.entries[0].name)
    }

    @Test
    fun 同名覆盖不增加数量且保持位置() {
        val first = ProfileBook().upsert("A", values, emptyList()).book
        val second = first.upsert("B", values, emptyList()).book
        val changed = values.copy(intervalMinutes = 60)

        val result = second.upsert("A", changed, listOf("Campus"))
        assertTrue(result.errors.isEmpty())
        assertEquals(2, result.book.size)
        assertEquals("A", result.book.entries[0].name)
        assertEquals(changed, result.book.entries[0].values)
        assertEquals(listOf("Campus"), result.book.entries[0].matchSsids)
        assertTrue(result.book.entries[0].isAuto)
        // 覆盖一个方案不能动到另一个方案
        assertEquals(values, result.book.entries[1].values)
    }

    @Test
    fun 超过12个报错且不写入() {
        var book = ProfileBook()
        for (i in 1..12) {
            val result = book.upsert("方案" + i, values, emptyList())
            assertTrue(result.errors.isEmpty())
            book = result.book
        }
        assertEquals(ProfileBook.MAX_PROFILES, book.size)

        val full = book.upsert("第 13 个", values, emptyList())
        assertEquals(12, full.book.size)
        assertFalse(full.errors.isEmpty())
        assertNull(full.book.find("第 13 个"))
    }

    @Test
    fun 不合法方案名被拒绝() {
        val book = ProfileBook()
        val badNames = listOf(
            "",
            "   ",
            "a/b",
            "a:b",
            "a*b",
            "a?b",
            "a<b",
            "a>b",
            "a|b",
            "a" + 92.toChar() + "b",
            "a" + 34.toChar() + "b",
            "a" + 10.toChar() + "b",
            "x".repeat(25),
        )
        for (bad in badNames) {
            val result = book.upsert(bad, values, emptyList())
            assertFalse("应拒绝方案名：" + bad, result.errors.isEmpty())
            assertEquals(0, result.book.size)
        }
    }

    @Test
    fun 名称长度上限为24() {
        assertEquals("x".repeat(24), ProfileBook.normalizeName("x".repeat(24)))
        assertEquals("", ProfileBook.normalizeName("x".repeat(25)))
    }

    @Test
    fun 删除方案() {
        val book = ProfileBook().upsert("A", values, emptyList()).book
            .upsert("B", values, emptyList()).book
        assertEquals(2, book.size)

        val afterDelete = book.delete("A")
        assertEquals(1, afterDelete.size)
        assertNull(afterDelete.find("A"))
        assertEquals(1, afterDelete.delete("不存在").size)
    }

    @Test
    fun 按SSID大小写不敏感挑方案() {
        val book = ProfileBook().upsert("教室", values, listOf("Campus-WiFi")).book
            .upsert("宿舍", values, listOf("Dorm")).book
        assertEquals("教室", book.pickBySsid("campus-wifi")?.name)
        assertEquals("教室", book.pickBySsid("  CAMPUS-WIFI  ")?.name)
        assertNull(book.pickBySsid("别的网"))
        assertNull(book.pickBySsid(""))
        assertNull(book.pickBySsid("   "))
    }

    @Test
    fun 匹配SSID去空白去重() {
        val result = ProfileBook().upsert("A", values, listOf(" Campus ", "", "campus", "Dorm"))
        assertEquals(listOf("Campus", "Dorm"), result.book.entries[0].matchSsids)
    }

    @Test
    fun 构造时后缀归一() {
        assertEquals("", ProfileValues(suffix = "@xx").suffix)
        assertEquals("", ProfileValues(suffix = "yd").suffix)
        assertEquals("", ProfileValues().suffix)
        assertEquals("@yd", ProfileValues(suffix = "@YD").suffix)
    }

    @Test
    fun 方案里带运营商后缀且切换互不影响() {
        val book = ProfileBook().upsert("宿舍", values.copy(suffix = "@yd"), listOf("Dorm")).book
            .upsert("校园", values.copy(suffix = ""), listOf("Campus")).book
        assertEquals("@yd", book.find("宿舍")?.values?.suffix)
        assertEquals("", book.find("校园")?.values?.suffix)

        // 覆盖方案时后缀跟着改，且只动这一份（切换方案 = 应用 values，后缀属于位置相关字段）
        val changed = book.upsert("宿舍", values.copy(suffix = "@dx"), listOf("Dorm"))
        assertEquals("@dx", changed.book.find("宿舍")?.values?.suffix)
        assertEquals("", changed.book.find("校园")?.values?.suffix)
    }
}

