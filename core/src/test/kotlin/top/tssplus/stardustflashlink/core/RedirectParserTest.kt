package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedirectParserTest {

    /** 2026-11-30 真机抓到的 BRAS 重定向，逐字保留。 */
    private val realLocation =
        "http://172.16.80.3/a79.htm?wlanuserip=10.12.11.125&mac=ba3d187248f9" +
            "&wlanacip=172.16.200.252&wlanacname=Ruijie_Ac_cc73fa" +
            "&url=http%3A%2F%2F9.9.9.9%2F&ssid=FJNY"

    @Test
    fun 解析真实重定向() {
        val p = RedirectParser.parse(realLocation)
        assertEquals("10.12.11.125", p.userIp)
        assertEquals("ba3d187248f9", p.userMac)
        assertEquals("172.16.200.252", p.acIp)
        assertEquals("Ruijie_Ac_cc73fa", p.acName)
        assertEquals("FJNY", p.ssid)
        assertTrue(p.isLoginReady)
    }

    @Test
    fun MAC_带分隔符时归一() {
        val p = RedirectParser.parse("http://172.16.80.3/a79.htm?mac=BA-3D-18-72-48-F9&wlanuserip=10.0.0.2")
        assertEquals("ba3d187248f9", p.userMac)
    }

    @Test
    fun 空地址返回空参数() {
        assertEquals(PortalParams.EMPTY, RedirectParser.parse(null))
        assertEquals(PortalParams.EMPTY, RedirectParser.parse(""))
        assertEquals(PortalParams.EMPTY, RedirectParser.parse("http://172.16.80.3/a79.htm"))
    }

    @Test
    fun 非法形状一律丢弃() {
        val p = RedirectParser.parse(
            "http://x/a79.htm?wlanuserip=999.1.1.1&mac=zzzz&wlanacip=1.2.3&wlanacname=bad name!"
        )
        assertEquals("", p.userIp)
        assertEquals("", p.userMac)
        assertEquals("", p.acIp)
        assertEquals("", p.acName)
        assertFalse(p.isLoginReady)
    }
}
