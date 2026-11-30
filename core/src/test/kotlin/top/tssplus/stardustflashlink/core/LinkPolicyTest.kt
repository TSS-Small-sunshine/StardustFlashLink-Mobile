package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.tssplus.stardustflashlink.core.net.ProbeResult

/**
 * LinkPolicy 是纯逻辑状态机，这里只验证「输入 → 决策」的语义，
 * 不涉及任何 IO、线程或时间。
 */
class LinkPolicyTest {

    private fun online() = ProbeResult(reachable = true, online = true)
    private fun offline() = ProbeResult(reachable = true, online = false)
    private fun unreachable() = ProbeResult(reachable = false, online = false)

    // ---------- onProbe ----------

    @Test
    fun 探测在线则进入在线态并清零() {
        val policy = LinkPolicy()
        policy.onDiscoverFailed()
        assertEquals(1, policy.attempts)

        assertEquals(LinkDecision.OnlineNow, policy.onProbe(online()))
        assertEquals(0, policy.attempts)
    }

    @Test
    fun 探测不可达走第一档退避() {
        val policy = LinkPolicy()
        assertEquals(LinkDecision.Wait(5), policy.onProbe(unreachable()))
        assertEquals(1, policy.attempts)
    }

    @Test
    fun 可达但离线要重登() {
        val policy = LinkPolicy()
        assertEquals(LinkDecision.ReloginNow, policy.onProbe(offline()))
        // 能连上网说明不是网络问题，重登本身不算失败，不应推进退避。
        assertEquals(0, policy.attempts)
    }

    // ---------- onLoginOutcome ----------

    @Test
    fun 登录成功与已在线都回到在线态并清零() {
        val policy = LinkPolicy()
        policy.onDiscoverFailed()
        policy.onDiscoverFailed()
        assertEquals(2, policy.attempts)

        assertEquals(LinkDecision.OnlineNow, policy.onLoginOutcome(LoginOutcome.Success, rediscovered = false))
        assertEquals(0, policy.attempts)

        policy.onLoginOutcome(LoginOutcome.Failed("x"), rediscovered = true)
        assertEquals(LinkDecision.OnlineNow, policy.onLoginOutcome(LoginOutcome.AlreadyOnline, rediscovered = false))
        assertEquals(0, policy.attempts)
    }

    @Test
    fun AC认证失败先重新发现参数() {
        val policy = LinkPolicy()
        assertEquals(
            LinkDecision.RediscoverNow,
            policy.onLoginOutcome(LoginOutcome.AcAuthFailed, rediscovered = false),
        )
        assertEquals(0, policy.attempts)
    }

    @Test
    fun AC认证失败且已重发现过则退避推进() {
        val policy = LinkPolicy()
        assertEquals(
            LinkDecision.Wait(5),
            policy.onLoginOutcome(LoginOutcome.AcAuthFailed, rediscovered = true),
        )
        assertEquals(
            LinkDecision.Wait(10),
            policy.onLoginOutcome(LoginOutcome.AcAuthFailed, rediscovered = true),
        )
        assertEquals(2, policy.attempts)
    }

    @Test
    fun 凭据错误停止重试() {
        val policy = LinkPolicy()
        val decision = policy.onLoginOutcome(LoginOutcome.BadCredentials, rediscovered = false)
        assertTrue(decision is LinkDecision.Halt)
        assertTrue((decision as LinkDecision.Halt).reason.contains("密码"))
    }

    @Test
    fun PC终端上限停止重试() {
        val policy = LinkPolicy()
        val decision = policy.onLoginOutcome(LoginOutcome.PcTerminalLimit, rediscovered = false)
        assertTrue(decision is LinkDecision.Halt)
        assertTrue((decision as LinkDecision.Halt).reason.contains("PC"))
    }

    @Test
    fun 其它失败走退避() {
        val policy = LinkPolicy()
        assertEquals(LinkDecision.Wait(5), policy.onLoginOutcome(LoginOutcome.Failed("boom"), rediscovered = true))
        assertEquals(LinkDecision.Wait(10), policy.onLoginOutcome(LoginOutcome.Failed("boom"), rediscovered = false))
    }

    // ---------- 退避序列 ----------

    @Test
    fun 连续失败退避序列_5_10_30_60_300_封顶() {
        val policy = LinkPolicy()
        val waits = (1..6).map {
            (policy.onLoginOutcome(LoginOutcome.Failed("boom"), rediscovered = true) as LinkDecision.Wait).seconds
        }
        assertEquals(listOf(5, 10, 30, 60, 300, 300), waits)
    }

    @Test
    fun 发现失败同样走退避序列() {
        val policy = LinkPolicy()
        val waits = (1..6).map { (policy.onDiscoverFailed() as LinkDecision.Wait).seconds }
        assertEquals(listOf(5, 10, 30, 60, 300, 300), waits)
    }

    @Test
    fun 成功后复位再次失败从5秒开始() {
        val policy = LinkPolicy()
        repeat(3) { policy.onDiscoverFailed() }
        assertEquals(3, policy.attempts)

        assertEquals(LinkDecision.OnlineNow, policy.onProbe(online()))
        assertEquals(0, policy.attempts)

        assertEquals(LinkDecision.Wait(5), policy.onProbe(unreachable()))
    }

    @Test
    fun reset后attempts归零且从第一档开始() {
        val policy = LinkPolicy()
        repeat(2) { policy.onDiscoverFailed() }
        assertEquals(2, policy.attempts)

        policy.reset()
        assertEquals(0, policy.attempts)
        assertEquals(LinkDecision.Wait(5), policy.onDiscoverFailed())
    }

    @Test
    fun 巡检间隔可配置且默认五分钟() {
        assertEquals(300, LinkPolicy().probeIntervalSeconds)
        assertEquals(60, LinkPolicy(probeIntervalSeconds = 60).probeIntervalSeconds)
    }
}
