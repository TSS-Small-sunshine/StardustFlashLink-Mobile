package top.tssplus.stardustflashlink.net

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.core.PortalParams
import top.tssplus.stardustflashlink.core.net.DrcomClient
import top.tssplus.stardustflashlink.core.net.ProbeResult

/**
 * core 的阻塞客户端只做协议，不碰线程；Android 侧统一在这里切 IO。
 *
 * 状态机（前台服务）在协程里调这些方法，这里保证不占主线程；
 * 也不用自己写 HTTP——协议与重定向解析全在 :core。
 */
class DrcomAndroid(
    /** 暂时用不到：后续要把请求绑到当前 Wi-Fi 网络（ConnectivityManager.bindProcessToNetwork）时要拿系统服务。 */
    @Suppress("UNUSED_PARAMETER") context: Context,
) {

    private val client = DrcomClient()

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
}
