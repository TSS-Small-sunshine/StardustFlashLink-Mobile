package top.tssplus.stardustflashlink.data

import android.content.Context

/**
 * 配置存储。
 *
 * TODO(安全，正式版必须做)：密码现在是 SharedPreferences 明文。
 * PC 版明文落盘在本机可接受（威胁模型是「本机 127.0.0.1 三道校验」），
 * 手机上不成立——设备丢失/被翻 = 凭据泄露。下一步换成
 * EncryptedSharedPreferences + Android Keystore。
 */
class Prefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("config", Context.MODE_PRIVATE)

    var gateway: String
        get() = sp.getString(KEY_GATEWAY, DEFAULT_GATEWAY) ?: DEFAULT_GATEWAY
        set(value) = sp.edit().putString(KEY_GATEWAY, value.trim()).apply()

    var account: String
        get() = sp.getString(KEY_ACCOUNT, "").orEmpty()
        set(value) = sp.edit().putString(KEY_ACCOUNT, value.trim()).apply()

    var password: String
        get() = sp.getString(KEY_PASSWORD, "").orEmpty()
        set(value) = sp.edit().putString(KEY_PASSWORD, value).apply()

    var terminalType: Int
        get() = sp.getInt(KEY_TERMINAL_TYPE, 2)
        set(value) = sp.edit().putInt(KEY_TERMINAL_TYPE, value).apply()

    var autoLogin: Boolean
        get() = sp.getBoolean(KEY_AUTO_LOGIN, false)
        set(value) = sp.edit().putBoolean(KEY_AUTO_LOGIN, value).apply()

    companion object {
        const val DEFAULT_GATEWAY = "172.16.80.3"
        private const val KEY_GATEWAY = "gateway"
        private const val KEY_ACCOUNT = "account"
        private const val KEY_PASSWORD = "password"
        private const val KEY_TERMINAL_TYPE = "terminal_type"
        private const val KEY_AUTO_LOGIN = "auto_login"
    }
}
