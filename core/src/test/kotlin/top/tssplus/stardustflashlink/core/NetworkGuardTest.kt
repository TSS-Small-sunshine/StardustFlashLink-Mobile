package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkGuardTest {

    private val config = GuardConfig(
        enabled = true,
        ssids = listOf("Campus-WiFi"),
        subnets = listOf("10.12.0.0/16", "172.16.200.0/24"),
    )

    @Test
    fun 守卫关闭一律放行() {
        val off = GuardConfig(enabled = false, ssids = listOf("Campus-WiFi"))
        assertTrue(NetworkGuard.decide(off, "别人的 Wi-Fi", listOf("192.168.1.5")).allowed)
    }

    @Test
    fun 白名单为空等于没配放行() {
        assertTrue(NetworkGuard.decide(GuardConfig(enabled = true), "别人的 Wi-Fi", listOf("8.8.8.8")).allowed)
    }

    @Test
    fun SSID命中放行且大小写不敏感() {
        assertTrue(NetworkGuard.decide(config, "campus-wifi", emptyList()).allowed)
        assertTrue(NetworkGuard.decide(config, "  CAMPUS-WIFI  ", emptyList()).allowed)
    }

    @Test
    fun 本地IP落在白名单网段内放行() {
        assertTrue(NetworkGuard.decide(config, "别人的 Wi-Fi", listOf("10.12.11.125")).allowed)
        assertTrue(NetworkGuard.decide(config, "", listOf("127.0.0.1", "172.16.200.252")).allowed)
    }

    @Test
    fun 都不命中则拒绝() {
        val decision = NetworkGuard.decide(config, "别人的 Wi-Fi", listOf("192.168.1.5"))
        assertFalse(decision.allowed)
        assertTrue(decision.reason.contains("不在校园网"))
    }

    @Test
    fun 信息缺失时fail_open放行() {
        assertTrue(NetworkGuard.decide(config, "", emptyList()).allowed)
    }

    @Test
    fun 只有IP且不命中时拒绝() {
        assertFalse(NetworkGuard.decide(config, "", listOf("192.168.1.5")).allowed)
    }

    @Test
    fun 非法CIDR跳过不炸() {
        val mixed = GuardConfig(
            enabled = true,
            ssids = listOf("Campus-WiFi"),
            subnets = listOf("不是网段", "10.0.0.0/33", "10.12.0.0/16"),
        )
        assertTrue(NetworkGuard.decide(mixed, "别人的 Wi-Fi", listOf("10.12.0.9")).allowed)

        val onlyBad = GuardConfig(enabled = true, ssids = listOf("Campus-WiFi"), subnets = listOf("x/y"))
        assertFalse(NetworkGuard.decide(onlyBad, "别人的 Wi-Fi", listOf("8.8.8.8")).allowed)
    }

    @Test
    fun 全零网段匹配任意IP() {
        val any = GuardConfig(enabled = true, subnets = listOf("0.0.0.0/0"))
        assertTrue(NetworkGuard.decide(any, "", listOf("8.8.8.8")).allowed)
    }
}

