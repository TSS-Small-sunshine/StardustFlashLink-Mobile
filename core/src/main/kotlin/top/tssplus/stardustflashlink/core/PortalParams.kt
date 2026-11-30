package top.tssplus.stardustflashlink.core

/**
 * 强制门户重定向里带回的登录参数。
 *
 * 实测（2026-11-30）：登录接口缺少 wlan_user_mac / wlan_ac_ip / wlan_ac_name
 * 会直接返回「AC认证失败」，所以这几个值必须从重定向里取，不能填占位。
 */
data class PortalParams(
    val userIp: String,
    val userMac: String,
    val acIp: String,
    val acName: String,
    val ssid: String = "",
) {
    val isLoginReady: Boolean
        get() = userIp.isNotBlank() && userMac.isNotBlank() && acIp.isNotBlank() && acName.isNotBlank()

    companion object {
        val EMPTY = PortalParams("", "", "", "")
    }
}
