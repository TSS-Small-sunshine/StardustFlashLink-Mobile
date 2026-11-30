package top.tssplus.stardustflashlink.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.core.SecretScrubber
import top.tssplus.stardustflashlink.net.DrcomAndroid

/** 测试连接结果。message 是给用户看的一句话，UI 直接展示。 */
data class TestResult(val ok: Boolean, val message: String)

/**
 * 测试连接：用配置页表单里「还没保存」的值走一次 探测 → 发现 → 登录。
 *
 * 不写 Prefs、不写日志文件：这只是试一下，失败不该污染正式配置，也不该在日志里留一堆假故障。
 * 网络异常一律转成一句人话，不往上抛（配置页不能因为一次测试闪退）。
 */
object TestConnection {

    suspend fun run(
        context: Context,
        gateway: String,
        account: String,
        password: String,
        suffix: String,
        terminalType: Int,
    ): TestResult {
        val host = gateway.trim()
        val user = account.trim()
        if (host.isEmpty()) return TestResult(false, "网关不能为空")
        if (user.isEmpty() || password.isEmpty()) return TestResult(false, "账号或密码不能为空")

        val client = DrcomAndroid(context)
        return try {
            val probe = client.probe(host)
            if (!probe.reachable) return TestResult(false, "网关不可达（先连校园 Wi-Fi）")
            if (probe.online) return TestResult(true, "已经在线")

            val params = client.discover()
            if (!params.isLoginReady) {
                return TestResult(false, "没拿到完整登录参数（可能不在校园网）")
            }

            val outcome = client.login(
                gateway = host,
                params = params,
                account = user,
                password = password,
                terminalType = terminalType,
                suffix = suffix,
            )
            TestResult(isSuccess(outcome), outcomeText(outcome))
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            TestResult(false, "测试失败：" + SecretScrubber.scrub(t.message ?: t.javaClass.simpleName))
        }
    }

    private fun isSuccess(outcome: LoginOutcome): Boolean =
        outcome == LoginOutcome.Success || outcome == LoginOutcome.AlreadyOnline

    private fun outcomeText(outcome: LoginOutcome): String = when (outcome) {
        LoginOutcome.Success -> "登录成功"
        LoginOutcome.AlreadyOnline -> "已经在线"
        LoginOutcome.AcAuthFailed -> "AC 认证失败"
        LoginOutcome.BadCredentials -> "账号或密码错误"
        LoginOutcome.PcTerminalLimit -> "被识别成 PC 终端"
        is LoginOutcome.Failed -> "失败：" + outcome.message
    }
}
