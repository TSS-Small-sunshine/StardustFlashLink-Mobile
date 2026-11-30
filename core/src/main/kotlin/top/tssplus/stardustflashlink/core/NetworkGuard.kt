package top.tssplus.stardustflashlink.core

/**
 * 网络位置守卫配置。
 *
 * ssids / subnets 是白名单：命中任意一条就认为「在校园网」。
 * 两者都空表示没配白名单 —— 守卫开着也没意义，按放行处理（与 PC protocol.guard_allows 一致）。
 */
data class GuardConfig(
    val enabled: Boolean = false,
    val ssids: List<String> = emptyList(),
    val subnets: List<String> = emptyList(),
)

/** 守卫判定结果。allowed=false 时 reason 是可以直接展示/落日志的一句中文说明。 */
data class GuardDecision(val allowed: Boolean, val reason: String = "")

/**
 * 网络位置守卫：不在校园网就不发认证请求（省电，也少撞无谓的失败）。
 *
 * **fail-open**：任何「判断信息拿不到」的情况都放行。
 * 理由：守卫是优化项，不是安全边界；宁可多发一次可能失败的登录，
 * 也不能因为读不到 SSID / IP 就让用户永远连不上网。
 */
object NetworkGuard {

    private val ALLOW = GuardDecision(true)

    private const val REASON_NOT_CAMPUS = "不在校园网（SSID / 网段都不在白名单里）"

    /**
     * @param currentSsid 当前 Wi-Fi 名，取不到传空串。
     * @param localIps 本机非回环 IPv4 列表，取不到传空列表。
     */
    fun decide(config: GuardConfig, currentSsid: String, localIps: List<String>): GuardDecision {
        if (!config.enabled) return ALLOW

        val ssids = config.ssids.map { it.trim() }.filter { it.isNotEmpty() }
        // 非法 CIDR 直接丢弃：配置写错一条不该让整次检查崩掉，也不该误判成「命中」。
        val cidrs = config.subnets.mapNotNull { parseCidr(it.trim()) }
        if (ssids.isEmpty() && cidrs.isEmpty()) return ALLOW

        val ssid = currentSsid.trim()
        if (ssid.isNotEmpty() && ssids.any { it.equals(ssid, ignoreCase = true) }) return ALLOW

        val ips = localIps.map { it.trim() }.filter { it.isNotEmpty() }
        if (ips.any { ip -> cidrs.any { it.contains(ip) } }) return ALLOW

        // 两种信息都拿不到 → 无法判断位置，按 fail-open 放行。
        if (ssid.isEmpty() && ips.isEmpty()) return ALLOW

        return GuardDecision(false, REASON_NOT_CAMPUS)
    }

    /** 一段 IPv4 CIDR。用 Long 表示地址，避免 Byte 的符号扩展问题。 */
    private data class Cidr(val network: Long, val mask: Long) {
        fun contains(ip: String): Boolean {
            val value = ipv4ToLong(ip) ?: return false
            return (value and mask) == network
        }
    }

    private fun parseCidr(raw: String): Cidr? {
        val slash = raw.indexOf('/')
        if (slash <= 0 || slash == raw.length - 1) return null
        val prefix = raw.substring(slash + 1).toIntOrNull() ?: return null
        if (prefix !in 0..32) return null
        val address = ipv4ToLong(raw.substring(0, slash)) ?: return null
        val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        return Cidr(address and mask, mask)
    }

    private fun ipv4ToLong(raw: String): Long? {
        val parts = raw.split('.')
        if (parts.size != 4) return null
        var value = 0L
        for (part in parts) {
            if (part.isEmpty() || part.length > 3) return null
            if (!part.all { it in '0'..'9' }) return null
            val octet = part.toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            value = (value shl 8) or octet.toLong()
        }
        return value
    }
}

