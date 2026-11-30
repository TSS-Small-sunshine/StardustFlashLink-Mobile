package top.tssplus.stardustflashlink.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * 一次网络变化。
 *
 * [connected] 只表示「现在存在默认网络」，不代表已经能上网：
 * 本 App 的常态恰恰是「连着 Wi-Fi 但没认证」，强制门户的 Wi-Fi 通常没有 VALIDATED 能力，
 * 拿它判在线会让状态机永远等不到重试。
 */
data class NetworkEvent(val connected: Boolean, val wifi: Boolean, val ssid: String)

/**
 * 监听默认网络变化：换 Wi-Fi / 重连时让状态机立刻重试，不用等退避到点。
 *
 * 只发事件，不做网络绑定/导航（不用 requestNetwork）。
 * 回调统一 post 到主线程：ConnectivityManager 的回调在系统线程上，服务端状态机是单线程的，
 * 直接回调会让「发现 → 登录 → 探测」穿插执行、把状态写乱。
 */
class NetworkMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var listener: ((NetworkEvent) -> Unit)? = null

    private var callback: ConnectivityManager.NetworkCallback? = null

    /** 重复 start 只换回调，不重复注册；没权限/系统不支持时静默降级（退避重试仍然有效）。 */
    @Synchronized
    fun start(onChange: (NetworkEvent) -> Unit) {
        listener = onChange
        val cm = connectivity ?: return
        if (callback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                publish(eventOf(network))
            }

            override fun onLost(network: Network) {
                // 默认网络没了，SSID 没有意义；状态机会据此进入退避，等下一次 onAvailable。
                publish(NetworkEvent(connected = false, wifi = false, ssid = ""))
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                publish(eventOf(network, caps))
            }
        }
        try {
            cm.registerDefaultNetworkCallback(cb)
            callback = cb
        } catch (t: Throwable) {
            // 没 ACCESS_NETWORK_STATE 或系统实现异常：退化成收不到网络事件，不能让服务崩。
        }
    }

    /** 幂等：重复调用不抛；stop 之后排队到主线程的事件也不再回调。 */
    @Synchronized
    fun stop() {
        listener = null
        val cm = connectivity
        val cb = callback
        callback = null
        if (cm != null && cb != null) {
            try {
                cm.unregisterNetworkCallback(cb)
            } catch (t: Throwable) {
                // 已被系统注销 / 重复 stop：忽略。
            }
        }
        main.removeCallbacksAndMessages(null)
    }

    /** 当前默认网络的 SSID；取不到（非 Wi-Fi / 无定位权限 / 系统脱敏）返回空串，绝不崩。 */
    fun currentSsid(): String {
        val fromCaps = try {
            val network = connectivity?.activeNetwork
            if (network == null) "" else ssidFromCaps(connectivity?.getNetworkCapabilities(network))
        } catch (t: Throwable) {
            ""
        }
        return fromCaps.ifEmpty { ssidFromWifiManager() }
    }

    /**
     * 当前默认网络上的本机 IPv4 地址（用于「网络位置守卫」的网段白名单）。
     * 拿不到返回空列表——守卫对空信息 fail-open，不能因此静默不干活。
     */
    fun currentLocalIps(): List<String> {
        return try {
            val network = connectivity?.activeNetwork ?: return emptyList()
            val properties = connectivity.getLinkProperties(network) ?: return emptyList()
            properties.linkAddresses.mapNotNull { it.address?.hostAddress }
                .filter { it.isNotBlank() && !it.contains(":") }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    private fun publish(event: NetworkEvent) {
        val target = listener ?: return
        // onCapabilitiesChanged 在系统线程上可能连续触发；统一回主线程排序。
        main.post {
            if (listener !== target) return@post
            try {
                target(event)
            } catch (t: Throwable) {
                // 监听者自己抛异常不能把主线程/服务带崩。
            }
        }
    }

    private fun eventOf(network: Network, caps: NetworkCapabilities? = null): NetworkEvent {
        val resolved = caps ?: try {
            connectivity?.getNetworkCapabilities(network)
        } catch (t: Throwable) {
            null
        }
        val wifi = resolved?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        // registerDefaultNetworkCallback 只在默认网络存在时回调，所以这里就是「有网可试」。
        return NetworkEvent(connected = true, wifi = wifi, ssid = if (wifi) ssidOf(resolved) else "")
    }

    private fun ssidOf(caps: NetworkCapabilities?): String =
        ssidFromCaps(caps).ifEmpty { ssidFromWifiManager() }

    /** transportInfo 从 API 29 才有；更低版本直接退回 WifiManager。 */
    private fun ssidFromCaps(caps: NetworkCapabilities?): String {
        if (caps == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ""
        return try {
            sanitizeSsid((caps.transportInfo as? WifiInfo)?.ssid)
        } catch (t: Throwable) {
            ""
        }
    }

    /** API 31 起标记废弃，但 8~11 的机器只能走这条路；没有定位权限时会抛 SecurityException。 */
    @Suppress("DEPRECATION")
    private fun ssidFromWifiManager(): String {
        return try {
            val wifi = appContext.getSystemService(WifiManager::class.java) ?: return ""
            sanitizeSsid(wifi.connectionInfo?.ssid)
        } catch (t: Throwable) {
            ""
        }
    }

    private fun sanitizeSsid(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return ""
        // WifiInfo 的 SSID 带引号（"Campus-WLAN"）；无权限时给 <unknown ssid> 或 0x 开头的占位。
        val name = value.removeSurrounding("\"")
        if (name.isEmpty() || name == UNKNOWN_SSID || name.startsWith("0x")) return ""
        return name
    }

    companion object {
        /** 系统在无定位 / 无 NEARBY_WIFI_DEVICES 权限时给的占位值。 */
        private const val UNKNOWN_SSID = "<unknown ssid>"
    }
}
