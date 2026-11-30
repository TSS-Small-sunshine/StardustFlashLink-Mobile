package top.tssplus.stardustflashlink.net

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.core.LoginRequest
import top.tssplus.stardustflashlink.core.PortalParams
import top.tssplus.stardustflashlink.core.PortalResponse
import top.tssplus.stardustflashlink.core.RedirectParser
import java.net.HttpURLConnection
import java.net.URL

/**
 * 认证客户端：参数发现 + 登录 + 在线探测。
 *
 * 协议细节见 docs/认证协议.md，2026-11-30 真机验证通过。
 * 所有拼接/解析逻辑都在 :core 纯 Kotlin 模块里，这里只负责 Android 侧的 HTTP。
 */
class DrcomClient(private val context: Context) {

    suspend fun discover(): PortalParams = withContext(Dispatchers.IO) { discoverBlocking() }

    suspend fun login(
        gateway: String,
        params: PortalParams,
        account: String,
        password: String,
        terminalType: Int,
    ): LoginOutcome = withContext(Dispatchers.IO) {
        val url = LoginRequest.build(
            host = gateway,
            params = params,
            account = account,
            password = password,
            terminalType = terminalType,
        )
        val res = get(url, followRedirects = true, timeoutMs = 12_000)
        PortalResponse.loginOutcome(res.body)
    }

    suspend fun isOnline(gateway: String): Boolean = withContext(Dispatchers.IO) {
        val url = "http://" + gateway + "/drcom/chkstatus?callback=cb&jsVersion=4.X"
        val res = try {
            get(url, followRedirects = true, timeoutMs = 8_000)
        } catch (t: Throwable) {
            return@withContext false
        }
        res.code in 200..399 && PortalResponse.isOnline(res.body)
    }

    private fun discoverBlocking(): PortalParams {
        for (probe in PROBES) {
            val res = try {
                get(probe, followRedirects = false, timeoutMs = 3_000)
            } catch (t: Throwable) {
                continue
            }
            val byLocation = RedirectParser.parse(res.location)
            if (byLocation.isLoginReady) return byLocation
            val byBody = RedirectParser.parse(res.body)
            if (byBody.isLoginReady) return byBody
        }
        return PortalParams.EMPTY
    }

    private data class Res(val code: Int, val location: String?, val body: String)

    private fun get(url: String, followRedirects: Boolean, timeoutMs: Int): Res {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.instanceFollowRedirects = followRedirects
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "*/*")
        try {
            val code = conn.responseCode
            val location = conn.getHeaderField("Location")
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return Res(code, location, body)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        /** 用真实移动端 UA；自定义串会被门户识别成未知终端。 */
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

        /** 强制门户探测地址：未认证时会被网关 302 到认证页，Location 里带登录参数。 */
        private val PROBES = listOf(
            "http://9.9.9.9/",
            "http://connect.rom.miui.com/generate_204",
            "http://www.msftconnecttest.com/connecttest.txt",
            "http://captive.apple.com/hotspot-detect.html",
            "http://detectportal.firefox.com/success.txt",
        )
    }
}
