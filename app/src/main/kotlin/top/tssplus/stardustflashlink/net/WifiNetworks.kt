package top.tssplus.stardustflashlink.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build

/**
 * 专门找「当前 Wi-Fi 网络」，SSID 与本机 IP 都从**它**上面取，而不是默认网络。
 *
 * 为什么不能看默认网络：手机开着移动数据时，蜂窝通常才是默认网络；校园网 Wi-Fi 因为还没认证、
 * 没有 VALIDATED 能力，抢不到默认网络的位置。只看默认网络的结果就是「SSID 一直空、请求走流量、
 * 网关永远不可达」——这正是用户反馈的「开流量就出 bug」。
 *
 * SSID 需要定位 / 附近设备权限（Android 8.1 起），没授权时系统返回 `<unknown ssid>`，这里统一当空串。
 */
class WifiNetworks(context: Context) {

    private val appContext = context.applicationContext
    private val connectivity = appContext.getSystemService(ConnectivityManager::class.java)

    /** 当前 Wi-Fi 的 [Network]；没有 Wi-Fi 返回 null。带 INTERNET 能力的优先。 */
    fun current(): Network? {
        val manager = connectivity ?: return null
        val networks = try {
            manager.allNetworks
        } catch (_: Throwable) {
            return null
        }
        var fallback: Network? = null
        for (network in networks) {
            val caps = try {
                manager.getNetworkCapabilities(network)
            } catch (_: Throwable) {
                null
            } ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return network
            if (fallback == null) fallback = network
        }
        return fallback
    }

    fun hasWifi(): Boolean = current() != null

    /** 当前 Wi-Fi 的 SSID；未连 Wi-Fi / 无权限 / 系统脱敏时返回空串。 */
    fun ssid(): String {
        val network = current()
        val fromCaps = network?.let { ssidFromCaps(it) }.orEmpty()
        return fromCaps.ifEmpty { ssidFromWifiManager() }
    }

    /** 当前 Wi-Fi 上的本机 IPv4（网段守卫用）；取不到返回空列表。 */
    fun localIps(): List<String> {
        val manager = connectivity ?: return emptyList()
        val network = current() ?: return emptyList()
        return try {
            manager.getLinkProperties(network)?.linkAddresses
                ?.mapNotNull { it.address?.hostAddress }
                ?.filter { it.isNotBlank() && !it.contains(":") }
                ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun ssidFromCaps(network: Network): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ""
        return try {
            val caps = connectivity?.getNetworkCapabilities(network) ?: return ""
            sanitize((caps.transportInfo as? WifiInfo)?.ssid)
        } catch (_: Throwable) {
            ""
        }
    }

    /** API 31 起标记废弃，但 8~11 的机器只能走这条路；没有定位权限时抛 SecurityException。 */
    @Suppress("DEPRECATION")
    private fun ssidFromWifiManager(): String {
        return try {
            val wifi = appContext.getSystemService(WifiManager::class.java) ?: return ""
            sanitize(wifi.connectionInfo?.ssid)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun sanitize(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return ""
        // WifiInfo 的 SSID 带引号（"Campus-WLAN"）；无权限时给 <unknown ssid> 或 0x 开头的占位。
        val name = value.removeSurrounding("\"")
        if (name.isEmpty() || name == UNKNOWN_SSID || name.startsWith("0x")) return ""
        return name
    }

    companion object {
        private const val UNKNOWN_SSID = "<unknown ssid>"
    }
}