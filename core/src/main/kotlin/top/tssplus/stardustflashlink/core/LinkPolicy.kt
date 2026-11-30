package top.tssplus.stardustflashlink.core

import top.tssplus.stardustflashlink.core.net.ProbeResult

/** 状态机决策：app 层照做即可，这里不做任何 IO。 */
sealed interface LinkDecision {
    /** 确认在线：进入巡检。 */
    data object OnlineNow : LinkDecision

    /** 在线但需要重新登录（探测到离线）。 */
    data object ReloginNow : LinkDecision

    /** 登录参数失效（AC认证失败），重新发现一次参数再登录。 */
    data object RediscoverNow : LinkDecision

    /** 退避等待 [seconds] 秒后重试。 */
    data class Wait(val seconds: Int) : LinkDecision

    /** 停止自动重试，等用户处理（凭据错误 / 实现缺陷）。 */
    data class Halt(val reason: String) : LinkDecision
}

/**
 * 重试策略。纯逻辑：输入「探测 / 登录结果」，输出「下一步动作」。
 * 真正的等待、HTTP、通知都在 app 层，所以这个类可以在 JVM 上直接单测。
 *
 * 依据 docs/认证协议.md 第 5 节：
 *  - result:1 / 已在线 → 成功，复位退避
 *  - AC认证失败 → 重新发现参数重试一次（只一次）
 *  - 密码 / 校验 / 账号 → 停止重试，提示用户
 *  - PC终端在线数已上限 → 实现 bug，不要傻重试
 */
class LinkPolicy(
    private val backoff: Backoff = Backoff(),
    /** 在线期间的巡检间隔（秒）。2.0.2.0 起可配（配置页按分钟填），默认仍是 5 分钟。 */
    val probeIntervalSeconds: Int = PROBE_INTERVAL_SECONDS,
) {

    /** 已经连续失败过的次数。 */
    val attempts: Int
        get() = backoff.attempts

    /** 探测结果 → 动作。reachable=false 表示网络还没通，不能当凭据错误。 */
    fun onProbe(result: ProbeResult): LinkDecision = when {
        result.online -> {
            backoff.reset()
            LinkDecision.OnlineNow
        }
        !result.reachable -> LinkDecision.Wait(backoff.nextDelaySeconds())
        else -> LinkDecision.ReloginNow
    }

    /**
     * 登录结果 → 动作。
     * @param rediscovered 本轮是否已经重新发现过参数：AC 认证失败只重发现一次，
     *   参数确实不对时不至于无限循环。
     */
    fun onLoginOutcome(outcome: LoginOutcome, rediscovered: Boolean): LinkDecision = when (outcome) {
        LoginOutcome.Success, LoginOutcome.AlreadyOnline -> {
            backoff.reset()
            LinkDecision.OnlineNow
        }
        LoginOutcome.AcAuthFailed ->
            if (rediscovered) LinkDecision.Wait(backoff.nextDelaySeconds()) else LinkDecision.RediscoverNow
        LoginOutcome.BadCredentials ->
            LinkDecision.Halt("账号或密码错误，请到「配置」页检查")
        LoginOutcome.PcTerminalLimit ->
            LinkDecision.Halt("被网关识别成 PC 终端（terminal_type 未生效）")
        is LoginOutcome.Failed -> LinkDecision.Wait(backoff.nextDelaySeconds())
    }

    /** 参数发现失败（没连上 Wi-Fi / 门户没重定向）→ 退避重试。 */
    fun onDiscoverFailed(): LinkDecision = LinkDecision.Wait(backoff.nextDelaySeconds())

    /** 换网 / 重连：退避清零，立刻重新探测。 */
    fun reset() {
        backoff.reset()
    }

    companion object {
        /**
         * 默认巡检间隔（秒）。5 分钟对校园网够用，也不至于白耗电。
         * 保留常量：老的调用方仍按它排程，同时作为 [probeIntervalSeconds] 的默认值来源。
         */
        const val PROBE_INTERVAL_SECONDS = 300
    }
}