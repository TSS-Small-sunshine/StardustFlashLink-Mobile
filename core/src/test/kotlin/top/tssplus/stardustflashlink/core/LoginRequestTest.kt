package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginRequestTest {

    private val params = PortalParams(
        userIp = "10.12.11.125",
        userMac = "ba3d187248f9",
        acIp = "172.16.200.252",
        acName = "Ruijie_Ac_cc73fa",
    )

    @Test
    fun 账号自动补_1_前缀() {
        assertEquals(",1,20230000001", LoginRequest.accountWithPrefix("20230000001"))
        assertEquals(",1,20230000001", LoginRequest.accountWithPrefix(",1,20230000001"))
    }

    @Test
    fun 密码里的井号必须百分号编码() {
        val q = LoginRequest.query(params, "20230000001", "abc#def")
        assertTrue(q.contains("user_password=abc%23def"))
        assertFalse(q.contains("#"))
    }

    @Test
    fun 手机终端类型为2() {
        val q = LoginRequest.query(params, "20230000001", "pwd")
        assertTrue(q.contains("terminal_type=2"))
        assertTrue(q.contains("login_method=1"))
        assertTrue(q.contains("jsVersion=4.2.1"))
    }

    @Test
    fun AC参数与真实MAC都要带上() {
        val q = LoginRequest.query(params, "20230000001", "pwd")
        assertTrue(q.contains("wlan_user_mac=ba3d187248f9"))
        assertTrue(q.contains("wlan_ac_ip=172.16.200.252"))
        assertTrue(q.contains("wlan_ac_name=Ruijie_Ac_cc73fa"))
        assertTrue(q.contains("wlan_user_ip=10.12.11.125"))
    }

    @Test
    fun 完整URL指向801的REST接口() {
        val url = LoginRequest.build("172.16.80.3", params, "20230000001", "pwd")
        assertTrue(url.startsWith("http://172.16.80.3:801/eportal/portal/login?"))
    }

    @Test
    fun 账号前缀在URL里被编码为_2C1_2C() {
        val q = LoginRequest.query(params, "20230000001", "pwd")
        assertTrue(q.contains("user_account=%2C1%2C20230000001"))
    }

    @Test
    fun 运营商后缀拼在账号后且被编码() {
        val q = LoginRequest.query(params, "20230000001", "pwd", suffix = "@yd")
        assertTrue(q.contains("user_account=%2C1%2C20230000001%40yd"))
    }

    @Test
    fun build也支持运营商后缀() {
        val url = LoginRequest.build("172.16.80.3", params, "20230000001", "pwd", suffix = "@dx")
        assertTrue(url.contains("user_account=%2C1%2C20230000001%40dx"))
    }

    @Test
    fun 默认无后缀时账号行为不变() {
        val q = LoginRequest.query(params, "20230000001", "pwd")
        assertTrue(q.contains("user_account=%2C1%2C20230000001&"))
        assertFalse(q.contains("%40"))
    }
}
