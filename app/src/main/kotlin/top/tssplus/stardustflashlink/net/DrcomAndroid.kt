package top.tssplus.stardustflashlink.net

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.core.PortalParams
import top.tssplus.stardustflashlink.core.SecretScrubber
import top.tssplus.stardustflashlink.core.net.DrcomClient
import top.tssplus.stardustflashlink.core.net.JdkHttpTransport
import top.tssplus.stardustflashlink.core.net.ProbeResult
import top.tssplus.stardustflashlink.data.AppLog

/**
 * core 的阻塞客户端只做协议；Android 侧统一在这里切 IO、把请求绑到 Wi-Fi，并写清楚每一步的日志。
 *
 * 为什么必须绑 Wi-Fi：手机开着移动数据时默认网络是蜂窝，不绑就会把认证请求发到流量上
 * （校园网关不可达、门户 302 拿到别的网络的重定向）。`Network.openConnection` 让这条连接
 * 走指定网络，不需要 bindProcessToNetwork 那种全局副作用。
 *
 * 日志落点：每次请求都会写「目标网络 + 耗时 + 结果」，真机上用
 * `adb logcat -s StardustFlashLink` 就能看到完整证据链（含失败原因），不用猜。
 */
class DrcomAndroid(context: Context) {

    private val wifi = WifiNetworks(context)

    private val client = DrcomClient(
        JdkHttpTransport { url ->
            val network = wifi.current()
            if (network != null) network.openConnection(url) else url.openConnection()
        },
    )

    suspend fun discover(): PortalParams = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        AppLog.log("NET", "发现参数：开始（" + networkLabel() + "）")
        val params = try {
            client.discover()
        } catch (t: Throwable) {
            AppLog.error("NET", "发现参数：异常 " + describe(t))
            throw t
        }
        AppLog.log("NET", 
            "发现参数：完成 " + (System.currentTimeMillis() - started) + "ms，ready=" + params.isLoginReady +
                " ip=" + params.userIp.ifBlank { "-" } + " ac=" + params.acName.ifBlank { "-" },
        )
        params
    }

    suspend fun login(
        gateway: String,
        params: PortalParams,
        account: String,
        password: String,
        terminalType: Int,
        suffix: String = "",
    ): LoginOutcome = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        // 账号打码、密码一个字都不进日志。
        AppLog.log("NET", 
            "登录请求：gateway=" + gateway + " account=" + SecretScrubber.maskAccount(account) +
                " suffix=" + suffix.ifBlank { "-" } + " terminal=" + terminalType + " 网络=" + networkLabel(),
        )
        val outcome = try {
            client.login(gateway, params, account, password, terminalType, suffix)
        } catch (t: Throwable) {
            AppLog.error("NET", "登录请求：异常 " + describe(t))
            throw t
        }
        val cost = System.currentTimeMillis() - started
        if (outcome is LoginOutcome.Success || outcome is LoginOutcome.AlreadyOnline) {
            AppLog.log("NET", "登录响应：" + outcomeLabel(outcome) + "（" + cost + "ms）")
        } else {
            AppLog.warn("NET", "登录响应：" + outcomeLabel(outcome) + "（" + cost + "ms）")
        }
        outcome
    }

    /** 只有 reachable=true 时 online=false 才是「被踢下线」；连不上网关不能判成密码错。 */
    suspend fun probe(gateway: String): ProbeResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val result = client.probe(gateway)
        val cost = System.currentTimeMillis() - started
        if (result.reachable) {
            AppLog.log("NET", "在线探测：可达 online=" + result.online + "（" + cost + "ms，网络=" + networkLabel() + "）")
        } else {
            AppLog.warn("NET", "在线探测：不可达（" + cost + "ms，网络=" + networkLabel() + "）")
        }
        result
    }

    /** 当前是否有 Wi-Fi 可用（状态机据此决定要不要发请求）。 */
    fun hasWifi(): Boolean = wifi.hasWifi()

    /** 请求实际走哪个网络 —— 排「开流量就出 bug」时最关键的一行。 */
    fun networkLabel(): String {
        return try {
            val network = wifi.current()
            if (network == null) {
                "无 Wi-Fi（走系统默认网络）"
            } else {
                "Wi-Fi " + wifi.ssid().ifBlank { "<无权限读名称>" } + " " + wifi.localIps().joinToString(",")
            }
        } catch (_: Throwable) {
            "网络未知"
        }
    }

    private fun outcomeLabel(outcome: LoginOutcome): String = when (outcome) {
        LoginOutcome.Success -> "认证成功"
        LoginOutcome.AlreadyOnline -> "已经在线"
        LoginOutcome.AcAuthFailed -> "AC 认证失败"
        LoginOutcome.BadCredentials -> "账号或密码错误"
        LoginOutcome.PcTerminalLimit -> "被识别成 PC 终端"
        is LoginOutcome.Failed -> "失败：" + outcome.message
    }

    private fun describe(t: Throwable): String {
        val message = t.message?.takeIf { it.isNotBlank() } ?: ""
        return t.javaClass.simpleName + (if (message.isEmpty()) "" else "：" + message)
    }
}