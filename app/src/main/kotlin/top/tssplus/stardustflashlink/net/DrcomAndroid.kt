package top.tssplus.stardustflashlink.net

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.core.PortalParams
import top.tssplus.stardustflashlink.core.net.DrcomClient
import top.tssplus.stardustflashlink.core.net.JdkHttpTransport
import top.tssplus.stardustflashlink.core.net.ProbeResult

/**
 * core 的阻塞客户端只做协议，不碰线程；Android 侧统一在这里切 IO，并**把请求绑到 Wi-Fi**。
 *
 * 为什么必须绑：手机开着移动数据时默认网络是蜂窝，不绑就会把认证请求发到流量上
 * （校园网关不可达、门户 302 拿到别的网络的重定向）。`Network.openConnection` 让这条连接
 * 走指定网络，不需要 bindProcessToNetwork 那种全局副作用。
 *
 * 拿不到 Wi-Fi Network 时回退到系统默认行为（不能因为解析失败就彻底不发请求）。
 */
class DrcomAndroid(context: Context) {

    private val wifi = WifiNetworks(context)

    private val client = DrcomClient(
        JdkHttpTransport { url ->
            val network = wifi.current()
            if (network != null) network.openConnection(url) else url.openConnection()
        },
    )

    suspend fun discover(): PortalParams = withContext(Dispatchers.IO) { client.discover() }

    suspend fun login(
        gateway: String,
        params: PortalParams,
        account: String,
        password: String,
        terminalType: Int,
        suffix: String = "",
    ): LoginOutcome = withContext(Dispatchers.IO) {
        client.login(gateway, params, account, password, terminalType, suffix)
    }

    /** 只有 reachable=true 时 online=false 才是「被踢下线」；连不上网关不能判成密码错。 */
    suspend fun probe(gateway: String): ProbeResult = withContext(Dispatchers.IO) { client.probe(gateway) }

    /** 当前是否有 Wi-Fi 可用（状态机据此决定要不要发请求）。 */
    fun hasWifi(): Boolean = wifi.hasWifi()
}