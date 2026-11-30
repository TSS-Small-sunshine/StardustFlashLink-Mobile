package top.tssplus.stardustflashlink.core

import java.net.URLDecoder

/**
 * 从 BRAS 的 302 Location（形如 http://172.16.80.3/a79.htm?wlanuserip=...&mac=...）
 * 里解析登录参数。纯函数，无 Android 依赖。
 */
object RedirectParser {

    fun parse(location: String?): PortalParams {
        if (location.isNullOrBlank()) return PortalParams.EMPTY
        val query = location.substringAfter('?', "")
        if (query.isEmpty()) return PortalParams.EMPTY
        val q = parseQuery(query)
        return PortalParams(
            userIp = Shapes.ipv4OrEmpty(q["wlanuserip"] ?: q["userip"] ?: q["wlan_user_ip"]),
            userMac = Shapes.normalizeMac(q["mac"] ?: q["wlanusermac"] ?: q["wlan_user_mac"]),
            acIp = Shapes.ipv4OrEmpty(q["wlanacip"] ?: q["nasip"] ?: q["wlan_ac_ip"]),
            acName = Shapes.acNameOrEmpty(
                q["wlanacname"] ?: q["wlancname"] ?: q["nasname"] ?: q["wlan_ac_name"]
            ),
            ssid = (q["ssid"] ?: "").take(64),
        )
    }

    /** 解析 query string，重复 key 以第一个为准。 */
    internal fun parseQuery(query: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = decode(pair.substring(0, idx))
            val value = decode(pair.substring(idx + 1))
            out.putIfAbsent(key, value)
        }
        return out
    }

    private fun decode(raw: String): String = try {
        URLDecoder.decode(raw, "UTF-8")
    } catch (_: IllegalArgumentException) {
        raw
    }
}
