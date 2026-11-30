package top.tssplus.stardustflashlink.core

import java.net.URLEncoder

/**
 * 拼登录 URL。
 *
 * 2026-11-30 真机验证通过的组合（浏览器原生请求，与 App 共存有效）：
 *   GET :801/eportal/portal/login
 *     login_method=1
 *     user_account=,1,<账号><后缀>  <- 必须带 ,1, 前缀；后缀 @yd/@dx/@lt 由用户选，空串=不变
 *     user_password=<percent-encoded>
 *     wlan_user_ip / wlan_user_ipv6 / wlan_user_mac / wlan_ac_ip / wlan_ac_name
 *     jsVersion=4.2.1
 *     terminal_type=2               <- 手机；PC 是 1
 *     lang=zh-cn / v / lang=zh
 *
 * 血的教训：密码里的 # 不做 percent-encode 会把后面整段 URL 截断，
 * 表现是「ldap auth error」，非常容易误判成密码错误。
 */
object LoginRequest {

    const val DEFAULT_PORT = 801
    const val PATH = "/eportal/portal/login"
    const val ACCOUNT_PREFIX = ",1,"
    const val JS_VERSION = "4.2.1"
    const val TERMINAL_MOBILE = 2
    const val TERMINAL_PC = 1

    fun build(
        host: String,
        params: PortalParams,
        account: String,
        password: String,
        terminalType: Int = TERMINAL_MOBILE,
        callback: String = "dr7001",
        v: Int = 1001,
        port: Int = DEFAULT_PORT,
        suffix: String = "",
    ): String = "http://" + host + ":" + port + PATH + "?" +
        query(params, account, password, terminalType, callback, v, suffix)

    /** 只拼 query，方便单测逐字断言。 */
    fun query(
        params: PortalParams,
        account: String,
        password: String,
        terminalType: Int = TERMINAL_MOBILE,
        callback: String = "dr7001",
        v: Int = 1001,
        suffix: String = "",
    ): String {
        val pairs = listOf(
            "callback" to callback,
            "login_method" to "1",
            // 运营商后缀（@yd / @dx / @lt）直接跟在账号后面；空串 = 行为与 2.0.1.0 完全一致。
            "user_account" to accountWithPrefix(account + suffix),
            "user_password" to password,
            "wlan_user_ip" to params.userIp,
            "wlan_user_ipv6" to "",
            "wlan_user_mac" to params.userMac,
            "wlan_ac_ip" to params.acIp,
            "wlan_ac_name" to params.acName,
            "jsVersion" to JS_VERSION,
            "terminal_type" to terminalType.toString(),
            "lang" to "zh-cn",
            "v" to v.toString(),
            "lang" to "zh",
        )
        return pairs.joinToString("&") { (k, value) -> enc(k) + "=" + enc(value) }
    }

    fun accountWithPrefix(account: String): String =
        if (account.startsWith(ACCOUNT_PREFIX)) account else ACCOUNT_PREFIX + account

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
