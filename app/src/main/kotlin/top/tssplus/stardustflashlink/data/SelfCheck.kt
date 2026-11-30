package top.tssplus.stardustflashlink.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import top.tssplus.stardustflashlink.core.GuardConfig
import top.tssplus.stardustflashlink.core.NetworkGuard
import top.tssplus.stardustflashlink.net.DrcomAndroid
import top.tssplus.stardustflashlink.net.WifiNetworks

/**
 * 一键诊断：把「连不上」拆成可判定的几步并逐条给出结论（同时写进日志，tag = DIAG）。
 *
 * 为什么需要它：真机上「连不上」可能是 Wi-Fi 不对、SSID 没权限、网关不通、门户参数拿不到、
 * 账号密码错…… 逐层排除比让用户截图 + 口述快得多。每一步都只做只读/幂等操作，不保存任何配置。
 */
object SelfCheck {

    private const val TAG = "DIAG"

    /** 返回逐行结论（最后一行是总结）；同时把每行写进日志。 */
    suspend fun run(context: Context): List<String> {
        val lines = mutableListOf<String>()
        val prefs = Prefs(context)
        val wifi = WifiNetworks(context)
        val client = DrcomAndroid(context)

        fun add(text: String) {
            lines += text
            AppLog.log(TAG, text)
        }

        add("设备：" + DeviceInfo.summary(context).replace("\n", " · "))

        // 1) Wi-Fi
        val hasWifi = wifi.hasWifi()
        val ssid = wifi.ssid()
        val ips = wifi.localIps()
        add("Wi-Fi：" + if (hasWifi) "已连接" else "未连接（认证必须连校园 Wi-Fi）")
        add("SSID：" + ssid.ifBlank { "<读不到：可能未授权「附近设备 / 定位」>" })
        add("本机 IP：" + ips.joinToString(",").ifBlank { "-" })
        add("SSID 权限：" + if (ssidPermissionGranted(context)) "已授权" else "未授权（方案自动切换 / 位置守卫会失效）")

        // 2) 配置
        add("网关：" + prefs.gateway + "，账号：" + (if (prefs.isConfigured) "已配置" else "未配置（先去「账户与登录密码」填写）"))

        // 3) 位置守卫
        val guard = prefs.guardConfig()
        val decision = NetworkGuard.decide(guard, ssid, ips)
        add("位置守卫：" + if (!guard.enabled) "关" else if (decision.allowed) "放行" else "拦截（" + decision.reason + "）")

        // 4) 网关可达性（TCP/HTTP）
        val started = System.currentTimeMillis()
        val probe = client.probe(prefs.gateway)
        val cost = System.currentTimeMillis() - started
        add(
            "在线探测：" + if (!probe.reachable) "网关不可达（" + cost + "ms，检查是否连对 Wi-Fi / 网关地址是否正确）"
            else if (probe.online) "已在线（" + cost + "ms）" else "网关可达但离线（" + cost + "ms，需要登录）",
        )

        // 5) 门户参数发现（只在网关可达时才有意义）
        if (probe.reachable) {
            val params = client.discover()
            add(
                "门户参数：" + if (params.isLoginReady) {
                    "就绪（ip=" + params.userIp + " ac=" + params.acName + "）"
                } else {
                    "没拿到完整参数（可能不在门户 Wi-Fi 下 / 网关地址不对）"
                },
            )
        }

        // 6) 总结（只给用户最该先做的一件事）
        val conclusion = when {
            !hasWifi -> "结论：先连上校园 Wi-Fi 再试"
            !prefs.isConfigured -> "结论：先到「账户与登录密码」填账号和密码"
            !probe.reachable -> "结论：网关不可达 —— 多半是 Wi-Fi 不是校园网，或网关地址填错"
            guard.enabled && !decision.allowed -> "结论：被网络位置守卫拦住了（不在白名单里）"
            probe.online -> "结论：已经在线，无需登录"
            else -> "结论：网络与参数正常，可直接点「立即登录」；若失败请把日志页导出给我"
        }
        add(conclusion)
        return lines
    }

    private fun ssidPermissionGranted(context: Context): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}