package top.tssplus.stardustflashlink.core.net

import top.tssplus.stardustflashlink.core.AccountSuffix
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.core.LoginRequest
import top.tssplus.stardustflashlink.core.PortalParams
import top.tssplus.stardustflashlink.core.PortalResponse
import top.tssplus.stardustflashlink.core.RedirectParser

/**
 * 协议客户端：发现参数 / 登录 / 在线探测。全阻塞，线程切换由 app 层负责。
 *
 * 协议细节见 docs/认证协议.md，2026-11-30 真机验证通过。
 * 这里不做任何策略判断（重试、退避在 LinkPolicy 里），也不打日志。
 */
class DrcomClient(private val transport: HttpTransport = JdkHttpTransport()) {

    /**
     * 任意 http 站点 → 302 Location 里的 wlanuserip/mac/wlanacip/wlanacname。
     *
     * 不跟随重定向（要读 Location），按 [PROBE_URLS] 顺序试，全部失败返回 EMPTY。
     * 请求之间不 sleep：5 个地址各自 3 秒超时已经足够，再加等待只会拖慢首屏。
     */
    fun discover(): PortalParams {
        for (url in PROBE_URLS) {
            val response = try {
                transport.execute(
                    HttpRequest(
                        url = url,
                        method = "GET",
                        headers = PROBE_HEADERS,
                        followRedirects = false,
                        timeoutMs = 3_000,
                    )
                )
            } catch (_: TransportException) {
                continue
            }
            val byLocation = RedirectParser.parse(response.location)
            if (byLocation.isLoginReady) return byLocation
            val byBody = RedirectParser.parse(response.body)
            if (byBody.isLoginReady) return byBody
        }
        return PortalParams.EMPTY
    }

    /**
     * GET :801/eportal/portal/login。
     *
     * 端口 / 路径 / callback / v 全部走 [LoginRequest] 默认值（真机已验证），
     * 这里绝不自作主张改参数——尤其不能碰 /drcom/login，那会把用户电脑挤下线。
     * 网络异常不抛，转成 [LoginOutcome.Failed]，由上层决定是否重试。
     */
    fun login(
        gateway: String,
        params: PortalParams,
        account: String,
        password: String,
        terminalType: Int = LoginRequest.TERMINAL_MOBILE,
        suffix: String = "",
    ): LoginOutcome {
        val url = LoginRequest.build(
            host = gateway,
            params = params,
            account = account,
            password = password,
            terminalType = terminalType,
            // 后缀来自配置文件，可能被手改成任意串；只认白名单，非法值按空串（等价旧行为）。
            suffix = AccountSuffix.normalize(suffix),
        )
        return try {
            val response = transport.execute(
                HttpRequest(
                    url = url,
                    method = "GET",
                    headers = PROBE_HEADERS,
                    followRedirects = true,
                    timeoutMs = 12_000,
                )
            )
            PortalResponse.loginOutcome(response.body)
        } catch (e: TransportException) {
            LoginOutcome.Failed("网络异常：" + e.message)
        }
    }

    /**
     * chkstatus 三态：连不上 = reachable=false，能连但 result!=1 = 离线。
     * 只有「连得上」才有资格判断凭据/参数问题，所以这两种情况必须分开表达。
     */
    fun probe(gateway: String): ProbeResult {
        val url = "http://" + gateway + "/drcom/chkstatus?callback=cb&jsVersion=4.X"
        return try {
            val response = transport.execute(
                HttpRequest(
                    url = url,
                    method = "GET",
                    headers = PROBE_HEADERS,
                    followRedirects = true,
                    timeoutMs = 8_000,
                )
            )
            ProbeResult(
                reachable = true,
                online = response.code in 200..399 && PortalResponse.isOnline(response.body),
            )
        } catch (_: TransportException) {
            ProbeResult(reachable = false, online = false)
        }
    }

    companion object {
        /** 用真实移动端 UA；自定义串会被门户识别成未知终端。 */
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

        /** REST 认证端口。 */
        const val PORTAL_PORT = 801

        /** 强制门户探测地址：未认证时会被网关 302 到认证页，Location 里带登录参数。 */
        val PROBE_URLS: List<String> = listOf(
            "http://9.9.9.9/",
            "http://connect.rom.miui.com/generate_204",
            "http://www.msftconnecttest.com/connecttest.txt",
            "http://captive.apple.com/hotspot-detect.html",
            "http://detectportal.firefox.com/success.txt",
        )

        private val PROBE_HEADERS: Map<String, String> = mapOf(
            "User-Agent" to USER_AGENT,
            "Accept" to "*/*",
        )
    }
}
