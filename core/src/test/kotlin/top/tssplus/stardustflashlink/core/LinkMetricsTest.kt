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

    private fun tagged(minutes: Long, level: String, tag: String, text: String): String =
        LogEvents.format(at(minutes), level, tag, text)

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

    @Test
    fun 带tag的真实样式日志与旧格式统计一致() {
        val taggedLines = listOf(
            tagged(0, "INFO", "SERVICE", "开始检查 (reason=periodic)"),
            tagged(1, "INFO", "NET", "已在线，无需登录"),
            tagged(2, "INFO", "SERVICE", "开始检查 (reason=periodic)"),
            tagged(3, "WARN", "NET", "网络不可达，5 秒后重试"),
            tagged(4, "INFO", "SERVICE", "开始检查 (reason=periodic)"),
            tagged(5, "INFO", "NET", "登录成功"),
            tagged(6, "INFO", "SERVICE", "开始检查 (reason=periodic)"),
            tagged(7, "INFO", "GUARD", "跳过检查（不在校园网）"),
            tagged(8, "INFO", "SERVICE", "开始检查 (reason=periodic)"),
            tagged(9, "ERROR", "NET", "登录失败：密码错误"),
        )
        // 同样的时间点、同样的文本，只是没有 [TAG] 列
        val plainLines = listOf(
            cycle(0),
            line(1, "已在线，无需登录"),
            cycle(2),
            line(3, "网络不可达，5 秒后重试"),
            cycle(4),
            line(5, "登录成功"),
            cycle(6),
            line(7, "跳过检查（不在校园网）"),
            cycle(8),
            line(9, "登录失败：密码错误"),
        )

        val taggedSummary = LinkMetrics.summarize(taggedLines, nowMillis = at(20))
        val plainSummary = LinkMetrics.summarize(plainLines, nowMillis = at(20))

        // 多出来的 [TAG] 列不能改变任何统计结果
        assertEquals(plainSummary, taggedSummary)
        assertEquals(5, taggedSummary.checks)
        assertEquals(1, taggedSummary.online)
        assertEquals(1, taggedSummary.relogin)
        assertEquals(2, taggedSummary.fail)
        assertEquals(1, taggedSummary.skip)
        assertEquals(50.0, taggedSummary.uptimePct!!, 0.0001)
        assertEquals(60_000L, taggedSummary.avgRecoverMs)
    }

    @Test
    fun 新旧格式混在同一批日志里也能统计() {
        val mixed = listOf(
            tagged(0, "INFO", "SERVICE", "开始检查 (reason=periodic)"),
            line(1, "已在线，无需登录"),
            cycle(2),
            tagged(3, "INFO", "NET", "登录成功"),
        )
        val summary = LinkMetrics.summarize(mixed, nowMillis = at(10))
        assertEquals(2, summary.checks)
        assertEquals(1, summary.online)
        assertEquals(1, summary.relogin)
        assertEquals(100.0, summary.uptimePct!!, 0.0001)
    }

    @Test
    fun tag不会混进text影响匹配() {
        // tag 本身叫「开始检查」也不该被当成周期起点；判定只读 parse 后的 text。
        val lines = listOf(
            tagged(0, "INFO", "开始检查", "随便一条普通日志"),
            cycle(1),
            tagged(2, "INFO", "SERVICE", "已在线，无需登录"),
        )
        val summary = LinkMetrics.summarize(lines, nowMillis = at(10))
        assertEquals(1, summary.checks)
        assertEquals(1, summary.online)
    }
}

