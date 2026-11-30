package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkMetricsTest {

    /** 整秒基准：日志时间戳精度是秒，取整秒可以让 format/parse 往返无误差。 */
    private val base = 1_700_000_000_000L

    private fun at(minutes: Long): Long = base + minutes * 60_000L

    private fun line(minutes: Long, text: String): String = LogEvents.format(at(minutes), "INFO", text)

    private fun cycle(minutes: Long, reason: String = "periodic"): String =
        line(minutes, "开始检查 (reason=" + reason + ")")

    @Test
    fun 单周期在线() {
        val summary = LinkMetrics.summarize(
            listOf(cycle(0), line(1, "已在线，无需登录")),
            nowMillis = at(10),
        )
        assertEquals(1, summary.checks)
        assertEquals(1, summary.online)
        assertEquals(0, summary.relogin)
        assertEquals(0, summary.fail)
        assertEquals(0, summary.skip)
        assertEquals(100.0, summary.uptimePct!!, 0.0001)
        assertNull(summary.avgRecoverMs)
        assertNull(summary.lastReloginAtMillis)
    }

    @Test
    fun 重登周期算恢复耗时() {
        val summary = LinkMetrics.summarize(
            listOf(cycle(0, "network"), line(3, "登录成功")),
            nowMillis = at(10),
        )
        assertEquals(1, summary.relogin)
        assertEquals(180_000L, summary.avgRecoverMs)
        assertEquals(at(3), summary.lastReloginAtMillis)
        assertEquals(100.0, summary.uptimePct!!, 0.0001)
    }

    @Test
    fun 登录失败算fail() {
        val summary = LinkMetrics.summarize(
            listOf(cycle(0), line(1, "登录失败：密码错误")),
            nowMillis = at(10),
        )
        assertEquals(1, summary.fail)
        assertEquals(0, summary.online)
        assertEquals(0.0, summary.uptimePct!!, 0.0001)
    }

    @Test
    fun 网络不可达也算fail() {
        val summary = LinkMetrics.summarize(
            listOf(cycle(0), line(0, "网络不可达，5 秒后重试")),
            nowMillis = at(10),
        )
        assertEquals(1, summary.fail)
    }

    @Test
    fun 旧格式登录结果失败也认() {
        val summary = LinkMetrics.summarize(
            listOf(cycle(0), line(1, "登录结果：失败（AC认证失败）")),
            nowMillis = at(10),
        )
        assertEquals(1, summary.fail)
    }

    @Test
    fun 跳过周期不算进在线率分母() {
        val summary = LinkMetrics.summarize(
            listOf(
                cycle(0),
                line(1, "跳过检查（不在校园网）"),
                cycle(2),
                line(3, "已在线，无需登录"),
            ),
            nowMillis = at(10),
        )
        assertEquals(2, summary.checks)
        assertEquals(1, summary.skip)
        assertEquals(1, summary.online)
        assertEquals(100.0, summary.uptimePct!!, 0.0001)
    }

    @Test
    fun 未配置账号的跳过同样计入skip() {
        val summary = LinkMetrics.summarize(
            listOf(cycle(0), line(1, "跳过检查（未配置账号）")),
            nowMillis = at(10),
        )
        assertEquals(1, summary.skip)
        assertNull(summary.uptimePct)
    }

    @Test
    fun 在线率保留一位小数() {
        val summary = LinkMetrics.summarize(
            listOf(
                cycle(0),
                line(1, "已在线，无需登录"),
                cycle(2),
                line(3, "登录成功"),
                cycle(4),
                line(5, "登录失败：boom"),
            ),
            nowMillis = at(10),
        )
        assertEquals(3, summary.checks)
        assertEquals(66.7, summary.uptimePct!!, 0.0001)
    }

    @Test
    fun 多次重登取平均并记录最近一次() {
        val summary = LinkMetrics.summarize(
            listOf(
                cycle(0),
                line(2, "登录成功"),
                cycle(4),
                line(7, "登录成功"),
            ),
            nowMillis = at(10),
        )
        assertEquals(2, summary.relogin)
        assertEquals(150_000L, summary.avgRecoverMs)
        assertEquals(at(7), summary.lastReloginAtMillis)
    }

    @Test
    fun 窗口外的周期不计入() {
        val old = listOf(cycle(-8 * 24 * 60), line(-8 * 24 * 60 + 1, "已在线，无需登录"))
        val recent = listOf(cycle(-1), line(0, "已在线，无需登录"))
        val summary = LinkMetrics.summarize(old + recent, nowMillis = at(0))
        assertEquals(1, summary.checks)
        assertEquals(1, summary.online)
    }

    @Test
    fun 天数可配且非法值回退七天() {
        val threeDaysAgo = listOf(cycle(-3 * 24 * 60), line(-3 * 24 * 60 + 1, "已在线，无需登录"))
        assertEquals(0, LinkMetrics.summarize(threeDaysAgo, nowMillis = at(0), days = 1).checks)
        assertEquals(1, LinkMetrics.summarize(threeDaysAgo, nowMillis = at(0), days = 0).checks)
        assertEquals(1, LinkMetrics.summarize(threeDaysAgo, nowMillis = at(0), days = 99).checks)
    }

    @Test
    fun 坏行跳过不抛() {
        val summary = LinkMetrics.summarize(
            listOf(
                "随便一行",
                "[] []",
                "",
                cycle(0),
                "不是日志行",
                line(1, "已在线，无需登录"),
            ),
            nowMillis = at(10),
        )
        assertEquals(1, summary.checks)
        assertEquals(1, summary.online)
    }

    @Test
    fun 没有周期就没有结果() {
        val summary = LinkMetrics.summarize(listOf(line(0, "已在线，无需登录")), nowMillis = at(10))
        assertEquals(0, summary.checks)
        assertEquals(0, summary.online)
        assertNull(summary.uptimePct)
    }

    @Test
    fun 未结束的周期不算结果() {
        val summary = LinkMetrics.summarize(listOf(cycle(0)), nowMillis = at(10))
        assertEquals(1, summary.checks)
        assertEquals(0.0, summary.uptimePct!!, 0.0001)
    }
}

