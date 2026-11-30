package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalResponseTest {

    @Test
    fun 成功响应() {
        val text = "dr1003({\"result\":1,\"msg\":\"Portal协议认证成功！\"});"
        assertEquals(LoginOutcome.Success, PortalResponse.loginOutcome(text))
    }

    @Test
    fun AC认证失败() {
        val text = "dr1003({\"result\":0,\"msg\":\"AC认证失败\",\"ret_code\":1});"
        assertEquals(LoginOutcome.AcAuthFailed, PortalResponse.loginOutcome(text))
    }

    @Test
    fun PC终端在线数已上限() {
        val text = "dr1003({\"result\":0,\"msg\":\"该账号PC终端在线数已上限\"});"
        assertEquals(LoginOutcome.PcTerminalLimit, PortalResponse.loginOutcome(text))
    }

    @Test
    fun 已在线视同成功() {
        val text = "dr1003({\"result\":0,\"msg\":\"终端IP已在线\",\"ret_code\":2});"
        assertEquals(LoginOutcome.AlreadyOnline, PortalResponse.loginOutcome(text))
    }

    @Test
    fun 非JSONP判失败() {
        assertEquals(LoginOutcome.Failed("响应不是 JSONP"), PortalResponse.loginOutcome("<html>404</html>"))
    }

    @Test
    fun chkstatus在线判定() {
        val online = "dr1002({\"result\":1,\"v4ip\":\"10.12.11.125\"});"
        val offline = "dr1002({\"result\":0,\"v4ip\":\"10.12.11.125\"});"
        assertTrue(PortalResponse.isOnline(online))
        assertFalse(PortalResponse.isOnline(offline))
        assertFalse(PortalResponse.isOnline("garbage"))
    }
}
