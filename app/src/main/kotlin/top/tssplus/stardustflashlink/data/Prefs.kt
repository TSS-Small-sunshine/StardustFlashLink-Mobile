package top.tssplus.stardustflashlink.data

import android.content.Context

/**
 * 配置存储。
 *
 * 密码是唯一需要保密的一项，走 [SecurePrefs]（Keystore AES-GCM 密文）；
 * 其余字段明文放 SharedPreferences("config")：不是秘密，明文才好用 adb 排查，也省一次解密。
 *
 * 旧版把密码明文写在 "config" 里，构造时做一次性迁移，见 init。
 */
class Prefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences(CONFIG_NAME, Context.MODE_PRIVATE)

    private val secrets = SecurePrefs(context)

    init {
        migrateLegacyPassword()
    }

    var gateway: String
        get() = sp.getString(KEY_GATEWAY, DEFAULT_GATEWAY) ?: DEFAULT_GATEWAY
        set(value) = sp.edit().putString(KEY_GATEWAY, value.trim()).apply()

    var account: String
        get() = sp.getString(KEY_ACCOUNT, "").orEmpty()
        set(value) = sp.edit().putString(KEY_ACCOUNT, value.trim()).apply()

    /** 解密失败（主密钥失效）时返回空串，isConfigured 随之变 false，UI 会提示重填。 */
    var password: String
        get() = secrets.getString(KEY_PASSWORD)
        set(value) = secrets.putString(KEY_PASSWORD, value)

    var terminalType: Int
        get() = sp.getInt(KEY_TERMINAL_TYPE, TERMINAL_MOBILE)
        set(value) = sp.edit().putInt(KEY_TERMINAL_TYPE, value).apply()

    /** 是否常驻保活（前台服务）。默认关：没配置好就常驻只会白耗电 + 挂个通知。 */
    var keepAliveEnabled: Boolean
        get() = sp.getBoolean(KEY_KEEP_ALIVE, false)
        set(value) = sp.edit().putBoolean(KEY_KEEP_ALIVE, value).apply()

    /** 开机自启（BootReceiver 用）。默认开——装它本来就是为了少动手。 */
    var autoStartOnBoot: Boolean
        get() = sp.getBoolean(KEY_AUTO_START_ON_BOOT, true)
        set(value) = sp.edit().putBoolean(KEY_AUTO_START_ON_BOOT, value).apply()

    /** 账号与密码都非空才算配置完成；密码解不开时这里是 false。 */
    val isConfigured: Boolean
        get() = account.isNotEmpty() && password.isNotEmpty()

    /**
     * 把旧明文密码搬进 SecurePrefs，然后立刻删掉明文条目。
     * 只在旧键还在时才动作，搬完即止，多进程/多次启动重复执行也不会把密码弄丢：
     * 已有的密文优先，不拿旧明文去覆盖它。
     */
    private fun migrateLegacyPassword() {
        try {
            if (!sp.contains(KEY_PASSWORD)) return
            val legacy = sp.getString(KEY_PASSWORD, "").orEmpty()
            if (legacy.isNotEmpty() && secrets.getString(KEY_PASSWORD).isEmpty()) {
                secrets.putString(KEY_PASSWORD, legacy)
            }
            sp.edit().remove(KEY_PASSWORD).apply()
        } catch (t: Throwable) {
            // 旧 prefs 被写坏（类型不符等）不该让 App 起不来：当没配置处理，用户重填。
        }
    }

    companion object {
        const val DEFAULT_GATEWAY = "172.16.80.3"
        const val TERMINAL_PC = 1
        const val TERMINAL_MOBILE = 2

        private const val CONFIG_NAME = "config"
        private const val KEY_GATEWAY = "gateway"
        private const val KEY_ACCOUNT = "account"
        /** 与旧版明文键同名，迁移时直接认它。 */
        private const val KEY_PASSWORD = "password"
        private const val KEY_TERMINAL_TYPE = "terminal_type"
        private const val KEY_KEEP_ALIVE = "keep_alive"
        private const val KEY_AUTO_START_ON_BOOT = "auto_start_on_boot"
    }
}
