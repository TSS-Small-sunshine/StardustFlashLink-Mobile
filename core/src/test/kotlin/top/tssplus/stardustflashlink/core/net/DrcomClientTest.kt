package top.tssplus.stardustflashlink.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.core.PortalParams

/**
 * DrcomClient 的单测：全部用假 [HttpTransport] 驱动，不联网、不 sleep。
 *
 * 重点不是「能跑」，而是防回归：登录 URL 一旦悄悄变成 /drcom/login，
 * 或者密码里的 # 忘了编码，真机上会把用户电脑踢下线 / 报 ldap auth error。
 */
class DrcomClientTest {

    private val params = PortalParams(
        userIp = "10.12.11.125",
        userMac = "ba3d187248f9",
        acIp = "172.16.200.252",
        acName = "Ruijie_Ac_cc73fa",
    )

    /** 2026-11-30 真机抓到的 BRAS 重定向（Location）。 */
    private val realLocation =
        "http://172.16.80.3/a79.htm?wlanuserip=10.1.2.3&mac=BA-3D-18-72-48-F9" +
            "&wlanacip=172.16.80.1&wlanacname=Ruijie_Ac_cc73fa"

    /** 假传输层：记录每个 request，响应由 lambda 决定。 */
    private class FakeTransport(
        private val answer: (HttpRequest) -> HttpResponse,
    ) : HttpTransport {
        val requests = mutableListOf<HttpRequest>()

        override fun execute(request: HttpRequest): HttpResponse {
            requests += request
            return answer(request)
        }
    }

    private fun loginWith(body: String): LoginOutcome {
        val client = DrcomClient(FakeTransport { HttpResponse(200, null, body) })
        return client.login("172.16.80.3", params, "20230000001", "pwd")
    }

    // ---------- 登录结果分类 ----------

    @Test
    fun 登录成功() {
        val outcome = loginWith("dr1003({\"result\":1,\"msg\":\"Portal协议认证成功！\"});")
        assertEquals(LoginOutcome.Success, outcome)
    }

    @Test
    fun 已在线_ret_code为2() {
        val outcome = loginWith("dr1003({\"result\":0,\"msg\":\"其它消息\",\"ret_code\":2});")
        assertEquals(LoginOutcome.AlreadyOnline, outcome)
    }

    @Test
    fun 已在线_msg含已在线() {
        val outcome = loginWith("dr1003({\"result\":0,\"msg\":\"终端IP已在线\"});")
        assertEquals(LoginOutcome.AlreadyOnline, outcome)
    }

    @Test
    fun AC认证失败() {
        val outcome = loginWith("dr1003({\"result\":0,\"msg\":\"AC认证失败\",\"ret_code\":1});")
        assertEquals(LoginOutcome.AcAuthFailed, outcome)
    }

    @Test
    fun 密码错误() {
        assertEquals(LoginOutcome.BadCredentials, loginWith("dr1003({\"result\":0,\"msg\":\"密码错误\"});"))
    }

    @Test
    fun 校验失败() {
        assertEquals(LoginOutcome.BadCredentials, loginWith("dr1003({\"result\":0,\"msg\":\"校验失败\"});"))
    }

    @Test
    fun 账号问题() {
        assertEquals(
            LoginOutcome.BadCredentials,
            loginWith("dr1003({\"result\":0,\"msg\":\"无法获取用户认证账号\"});"),
        )
    }

    @Test
    fun PC终端在线数已上限() {
        assertEquals(
            LoginOutcome.PcTerminalLimit,
            loginWith("dr1003({\"result\":0,\"msg\":\"该账号PC终端在线数已上限\"});"),
        )
    }

    @Test
    fun 网络异常转成Failed且不抛出() {
        val fake = FakeTransport { throw TransportException("connect timed out") }
        val outcome = DrcomClient(fake).login("172.16.80.3", params, "20230000001", "pwd")
        assertEquals(LoginOutcome.Failed("网络异常：connect timed out"), outcome)
    }

    // ---------- 登录 URL 逐字校验（防回归，最重要） ----------

    @Test
    fun 登录URL走801的REST接口且参数逐字正确() {
        val fake = FakeTransport { HttpResponse(200, null, "dr1003({\"result\":1});") }
        DrcomClient(fake).login("172.16.80.3", params, "20230000001", "a#b")
        val url = fake.requests.single().url

        assertTrue(url.startsWith("http://172.16.80.3:801/eportal/portal/login?"))
        assertTrue(url.contains(":801/eportal/portal/login"))
        // 账号必须带 ,1, 前缀，且被 percent-encode。
        assertTrue(url.contains("user_account=%2C1%2C20230000001"))
        // terminal_type=2：不带就会被算成 PC 终端，撞「PC终端在线数已上限」。
        assertTrue(url.contains("terminal_type=2"))
        // 密码里的 # 必须编码，否则 URL 在 # 处截断，后面参数（含 terminal_type）全丢。
        assertTrue(url.contains("user_password=a%23b"))
        assertFalse("URL 里不能出现裸 #（会被浏览器/服务端截断）", url.contains("#"))
        assertFalse("绝不能走 /drcom/login（单会话语义，会踢掉用户电脑）", url.contains("/drcom/login"))
    }

    @Test
    fun 登录请求跟随重定向且超时12秒() {
        val fake = FakeTransport { HttpResponse(200, null, "ok") }
        DrcomClient(fake).login("172.16.80.3", params, "20230000001", "pwd")
        val request = fake.requests.single()
        assertTrue(request.followRedirects)
        assertEquals(12_000, request.timeoutMs)
    }

    // ---------- discover ----------

    @Test
    fun 发现参数从302的Location解析() {
        val fake = FakeTransport { HttpResponse(302, realLocation, "") }
        val resolved = DrcomClient(fake).discover()

        assertEquals("10.1.2.3", resolved.userIp)
        assertEquals("ba3d187248f9", resolved.userMac)
        assertEquals("172.16.80.1", resolved.acIp)
        assertEquals("Ruijie_Ac_cc73fa", resolved.acName)
        assertTrue(resolved.isLoginReady)

        val request = fake.requests.single()
        assertFalse("发现参数不能跟随重定向", request.followRedirects)
        assertEquals(3_000, request.timeoutMs)
        assertEquals(DrcomClient.USER_AGENT, request.headers["User-Agent"])
        assertEquals("*/*", request.headers["Accept"])
    }

    @Test
    fun 第一个探测地址失败后继续用第二个() {
        val fake = FakeTransport { request ->
            if (request.url == DrcomClient.PROBE_URLS[0]) throw TransportException("unreachable")
            HttpResponse(302, realLocation, "")
        }
        val resolved = DrcomClient(fake).discover()

        assertTrue(resolved.isLoginReady)
        assertEquals(DrcomClient.PROBE_URLS[1], fake.requests[1].url)
        assertEquals(2, fake.requests.size)
    }

    @Test
    fun Location缺失时用body兜底() {
        val fake = FakeTransport { HttpResponse(200, null, realLocation) }
        val resolved = DrcomClient(fake).discover()
        assertTrue(resolved.isLoginReady)
        assertEquals("ba3d187248f9", resolved.userMac)
    }

    @Test
    fun 全部探测失败返回EMPTY() {
        val fake = FakeTransport { throw TransportException("boom") }
        assertEquals(PortalParams.EMPTY, DrcomClient(fake).discover())
        assertEquals(DrcomClient.PROBE_URLS.size, fake.requests.size)
    }

    @Test
    fun MAC非法时userMac为空且参数不可用() {
        val badLocation =
            "http://172.16.80.3/a79.htm?wlanuserip=10.1.2.3&mac=zzzz" +
                "&wlanacip=172.16.80.1&wlanacname=Ruijie_Ac_cc73fa"
        val fake = FakeTransport { HttpResponse(302, badLocation, "") }
        val resolved = DrcomClient(fake).discover()

        assertEquals("", resolved.userMac)
        assertFalse(resolved.isLoginReady)
    }

    @Test
    fun 探测地址列表照搬旧实现() {
        assertEquals(
            listOf(
                "http://9.9.9.9/",
                "http://connect.rom.miui.com/generate_204",
                "http://www.msftconnecttest.com/connecttest.txt",
                "http://captive.apple.com/hotspot-detect.html",
                "http://detectportal.firefox.com/success.txt",
            ),
            DrcomClient.PROBE_URLS,
        )
    }

    // ---------- probe ----------

    @Test
    fun 探测在线() {
        val fake = FakeTransport {
            HttpResponse(200, null, "cb({\"result\":1,\"v4ip\":\"10.1.2.3\"});")
        }
        val result = DrcomClient(fake).probe("172.16.80.3")

        assertEquals(ProbeResult(reachable = true, online = true), result)
        val request = fake.requests.single()
        assertEquals(
            "http://172.16.80.3/drcom/chkstatus?callback=cb&jsVersion=4.X",
            request.url,
        )
        assertTrue(request.url.contains("/drcom/chkstatus"))
        assertFalse("探测走 80 端口，不是 REST 的 801", request.url.contains(":801"))
        assertTrue(request.followRedirects)
        assertEquals(8_000, request.timeoutMs)
    }

    @Test
    fun 探测可达但离线() {
        val fake = FakeTransport { HttpResponse(200, null, "cb({\"result\":0});") }
        assertEquals(
            ProbeResult(reachable = true, online = false),
            DrcomClient(fake).probe("172.16.80.3"),
        )
    }

    @Test
    fun 探测不可达() {
        val fake = FakeTransport { throw TransportException("timeout") }
        assertEquals(
            ProbeResult(reachable = false, online = false),
            DrcomClient(fake).probe("172.16.80.3"),
        )
    }

    // ---------- 运营商后缀（2.0.2.0） ----------

    @Test
    fun 运营商后缀进账号且被编码() {
        val fake = FakeTransport { HttpResponse(200, null, "ok") }
        DrcomClient(fake).login("172.16.80.3", params, "20230000001", "pwd", suffix = "@yd")
        val url = fake.requests.single().url
        assertTrue(url.contains("user_account=%2C1%2C20230000001%40yd"))
    }

    @Test
    fun 非法后缀按空串处理() {
        val fake = FakeTransport { HttpResponse(200, null, "ok") }
        DrcomClient(fake).login("172.16.80.3", params, "20230000001", "pwd", suffix = "@xx")
        val url = fake.requests.single().url
        assertTrue(url.contains("user_account=%2C1%2C20230000001&"))
        assertFalse(url.contains("%40"))
    }
}
