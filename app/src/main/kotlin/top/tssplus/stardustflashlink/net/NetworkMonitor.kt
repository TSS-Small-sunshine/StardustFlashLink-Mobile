package top.tssplus.stardustflashlink.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper

/**
 * 一次网络变化。
 *
 * [connected] 只表示「现在存在可用网络」，不代表能上网：本 App 的常态恰恰是
 * 「连着校园网 Wi-Fi 但还没认证」，强制门户的 Wi-Fi 通常没有 VALIDATED 能力。
 * [wifi] 表示当前是否存在 Wi-Fi 网络（**不**表示它是默认网络——开着移动数据时默认网络是蜂窝）。
 */
data class NetworkEvent(val connected: Boolean, val wifi: Boolean, val ssid: String)

/**
 * 监听网络变化，让状态机立刻重试，不用等退避到点。
 *
 * 注册两条回调，缺一不可：
 *  1. `registerDefaultNetworkCallback`：默认网络（通常是蜂窝）变化时醒来；
 *  2. Wi-Fi 专属 `registerNetworkCallback`：**开着移动数据时**，Wi-Fi 连上/断开并不会改变默认网络，
 *     只靠第 1 条会收不到事件 —— 状态机就会一直等下次巡检。这是「开流量出 bug」的一半原因。
 *
 * 只发事件，不做网络绑定/导航；回调统一 post 到主线程，避免状态机被多线程穿插写乱。
 */
class NetworkMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
    private val wifi = WifiNetworks(appContext)
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var listener: ((NetworkEvent) -> Unit)? = null

    private var defaultCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null

    /** 重复 start 只换回调，不重复注册；注册失败静默降级（探测 + 退避仍然有效）。 */
    @Synchronized
    fun start(onChange: (NetworkEvent) -> Unit) {
        listener = onChange
        val manager = connectivity ?: return
        registerDefault(manager)
        registerWifi(manager)
    }

    /** 幂等：重复调用不抛；stop 之后排队到主线程的事件也不再回调。 */
    @Synchronized
    fun stop() {
        listener = null
        val manager = connectivity
        val default = defaultCallback
        val wifiCb = wifiCallback
        defaultCallback = null
        wifiCallback = null
        if (manager != null) {
            for (callback in listOfNotNull(default, wifiCb)) {
                try {
                    manager.unregisterNetworkCallback(callback)
                } catch (_: Throwable) {
                    // 已被系统注销 / 重复 stop：忽略。
                }
            }
        }
        main.removeCallbacksAndMessages(null)
    }

    /** 当前 Wi-Fi 的 SSID；取不到（未连 Wi-Fi / 无权限 / 系统脱敏）返回空串，绝不崩。 */
    fun currentSsid(): String = wifi.ssid()

    /** 当前 Wi-Fi 上的本机 IPv4（网段守卫用）。 */
    fun currentLocalIps(): List<String> = wifi.localIps()

    /** 是否存在 Wi-Fi 网络 —— 没有 Wi-Fi 时状态机不该发认证请求（会走移动数据）。 */
    fun hasWifi(): Boolean = wifi.hasWifi()

    private fun registerDefault(manager: ConnectivityManager) {
        if (defaultCallback != null) return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = publish(currentEvent())
            override fun onLost(network: Network) = publish(currentEvent())
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
                publish(currentEvent())
        }
        try {
            manager.registerDefaultNetworkCallback(callback)
            defaultCallback = callback
        } catch (_: Throwable) {
            // 没有 ACCESS_NETWORK_STATE 或系统实现异常：退化成收不到网络事件，不能让服务崩。
        }
    }

    private fun registerWifi(manager: ConnectivityManager) {
        if (wifiCallback != null) return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = publish(currentEvent())
            override fun onLost(network: Network) = publish(currentEvent())
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
                publish(currentEvent())
        }
        try {
            manager.registerNetworkCallback(request, callback)
            wifiCallback = callback
        } catch (_: Throwable) {
            // 同上：拿不到 Wi-Fi 事件只影响「换网立刻重试」，巡检仍会兜住。
        }
    }

    /** 每次回调都重新取一遍现场状态，避免缓存与系统不一致。 */
    private fun currentEvent(): NetworkEvent {
        val hasWifi = wifi.hasWifi()
        val ssid = if (hasWifi) wifi.ssid() else ""
        val connected = hasWifi || activeNetworkExists()
        return NetworkEvent(connected = connected, wifi = hasWifi, ssid = ssid)
    }

    private fun activeNetworkExists(): Boolean = try {
        connectivity?.activeNetwork != null
    } catch (_: Throwable) {
        false
    }

    private fun publish(event: NetworkEvent) {
        val target = listener ?: return
        // 系统回调在 ConnectivityManager 线程上；统一回主线程排序，避免状态机被穿插执行。
        main.post {
            if (listener !== target) return@post
            try {
                target(event)
            } catch (_: Throwable) {
                // 监听者自己抛异常不能把主线程 / 服务带崩。
            }
        }
    }
}