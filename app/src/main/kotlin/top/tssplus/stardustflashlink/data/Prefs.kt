package top.tssplus.stardustflashlink.data

import android.content.Context
import top.tssplus.stardustflashlink.core.AccountSuffix
import top.tssplus.stardustflashlink.core.GuardConfig
import top.tssplus.stardustflashlink.core.ProfileValues

/**
 * 配置存储。
 *
 * 密码是唯一需要保密的一项，走 [SecurePrefs]（Keystore AES-GCM 密文）；
 * 其余字段明文放 SharedPreferences("config")：不是秘密，明文才好用 adb 排查，也省一次解密。
 *
 * 旧版把密码明文写在 "config" 里，构造时做一次性迁移，见 [migrateLegacyPassword]。
 *
 * 方案（[ProfileStore]）只快照这里与「位置」有关的字段，账号密码永远不进方案。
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

    /**
     * 运营商后缀，只允许 "" / "@yd" / "@dx" / "@lt"（与 PC 版 ALLOWED_SUFFIXES 一致）。
     * 读写都过白名单归一：坏值一律当空串，绝不让它拼进 user_account 把账号搞坏。
     */
    var suffix: String
        get() = AccountSuffix.normalize(sp.getString(KEY_SUFFIX, ""))
        set(value) = sp.edit().putString(KEY_SUFFIX, AccountSuffix.normalize(value)).apply()

    /** 解密失败（主密钥失效）时返回空串，isConfigured 随之变 false，UI 会提示重填。 */
    var password: String
        get() = secrets.getString(KEY_PASSWORD)
        set(value) = secrets.putString(KEY_PASSWORD, value)

    var terminalType: Int
        get() = sp.getInt(KEY_TERMINAL_TYPE, TERMINAL_MOBILE)
        set(value) = sp.edit().putInt(KEY_TERMINAL_TYPE, value).apply()

    /** 巡检间隔（分钟）。读写都夹到 1..1440：0 会让状态机空转，过大等于放弃保活。 */
    var intervalMinutes: Int
        get() = sp.getInt(KEY_INTERVAL_MINUTES, DEFAULT_INTERVAL_MINUTES)
            .coerceIn(MIN_INTERVAL_MINUTES, MAX_INTERVAL_MINUTES)
        set(value) = sp.edit()
            .putInt(KEY_INTERVAL_MINUTES, value.coerceIn(MIN_INTERVAL_MINUTES, MAX_INTERVAL_MINUTES))
            .apply()

    /** 网络位置守卫：开了以后不在白名单内就不发认证请求，省电也少制造无谓失败。 */
    var guardEnabled: Boolean
        get() = sp.getBoolean(KEY_GUARD_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_GUARD_ENABLED, value).apply()

    /** SSID 白名单原始文本（逗号/分号/换行分隔），解析见 [ssidList]。 */
    var guardSsids: String
        get() = sp.getString(KEY_GUARD_SSIDS, "").orEmpty()
        set(value) = sp.edit().putString(KEY_GUARD_SSIDS, value).apply()

    /** 网段白名单原始文本，解析见 [subnetList]。 */
    var guardSubnets: String
        get() = sp.getString(KEY_GUARD_SUBNETS, "").orEmpty()
        set(value) = sp.edit().putString(KEY_GUARD_SUBNETS, value).apply()

    /** 是否常驻保活（前台服务）。默认关：没配置好就常驻只会白耗电 + 挂个通知。 */
    var keepAliveEnabled: Boolean
        get() = sp.getBoolean(KEY_KEEP_ALIVE, false)
        set(value) = sp.edit().putBoolean(KEY_KEEP_ALIVE, value).apply()

    /** 开机自启（BootReceiver 用）。默认开——装它本来就是为了少动手。 */
    var autoStartOnBoot: Boolean
        get() = sp.getBoolean(KEY_AUTO_START_ON_BOOT, true)
        set(value) = sp.edit().putBoolean(KEY_AUTO_START_ON_BOOT, value).apply()

    /** 按 Wi-Fi 自动切方案。默认关：手动优先，别在别人的校园网里被自动改配置。 */
    var profilesAutoSwitch: Boolean
        get() = sp.getBoolean(KEY_PROFILES_AUTO_SWITCH, false)
        set(value) = sp.edit().putBoolean(KEY_PROFILES_AUTO_SWITCH, value).apply()

    /** 当前生效的方案名；空串 = 没套任何方案（手改过配置后自然就是这个状态）。 */
    var activeProfile: String
        get() = sp.getString(KEY_ACTIVE_PROFILE, "").orEmpty()
        set(value) = sp.edit().putString(KEY_ACTIVE_PROFILE, value.trim()).apply()

    /** 主题：system / light / dark（对标 FlClash「主题」设置）。 */
    var themeMode: String
        get() = normalizeChoice(sp.getString(KEY_THEME_MODE, ""), THEME_MODES, THEME_SYSTEM)
        set(value) = sp.edit()
            .putString(KEY_THEME_MODE, normalizeChoice(value, THEME_MODES, THEME_SYSTEM))
            .apply()

    /** 底栏样式：floating（悬浮胶囊）/ fixed（贴底通栏）。 */
    var navStyle: String
        get() = normalizeChoice(sp.getString(KEY_NAV_STYLE, ""), NAV_STYLES, NAV_FLOATING)
        set(value) = sp.edit()
            .putString(KEY_NAV_STYLE, normalizeChoice(value, NAV_STYLES, NAV_FLOATING))
            .apply()

    /** 页面切换/卡片动画：fade（淡入）/ slide（滑动）。 */
    var cardAnimation: String
        get() = normalizeChoice(sp.getString(KEY_CARD_ANIMATION, ""), ANIMATIONS, ANIMATION_FADE)
        set(value) = sp.edit()
            .putString(KEY_CARD_ANIMATION, normalizeChoice(value, ANIMATIONS, ANIMATION_FADE))
            .apply()

    /** 账号与密码都非空才算配置完成；密码解不开时这里是 false。 */
    val isConfigured: Boolean
        get() = account.isNotEmpty() && password.isNotEmpty()

    /** 把当前配置里与「位置」有关的那部分拍成快照，存方案时用。 */
    fun toProfileValues(): ProfileValues = ProfileValues(
        gateway = gateway,
        intervalMinutes = intervalMinutes,
        guardEnabled = guardEnabled,
        guardSsids = ssidList(),
        guardSubnets = subnetList(),
        // 运营商也随位置变：宿舍走运营商、校园内直连，所以后缀属于「位置快照」而不是身份。
        suffix = suffix,
    )

    /**
     * 套用方案：只写位置相关字段，并记下当前方案名。
     * 账号密码属于用户身份，不随位置切换——所以这里绝不碰 account / password，
     * 方案文件里也就不会出现任何凭据。
     */
    fun applyProfile(values: ProfileValues, name: String) {
        gateway = values.gateway
        intervalMinutes = values.intervalMinutes
        guardEnabled = values.guardEnabled
        guardSsids = values.guardSsids.joinToString(SEPARATOR)
        guardSubnets = values.guardSubnets.joinToString(SEPARATOR)
        // setter 里会再过一次 AccountSuffix.normalize，方案里存了脏值也不会拼进 user_account。
        this.suffix = values.suffix
        activeProfile = name
    }

    fun guardConfig(): GuardConfig = GuardConfig(
        enabled = guardEnabled,
        ssids = ssidList(),
        subnets = subnetList(),
    )

    fun ssidList(): List<String> = splitList(guardSsids)

    fun subnetList(): List<String> = splitList(guardSubnets)

    /**
     * 白名单解析：只按逗号/分号/换行切，不按空格切——SSID 本身可能含空格。
     * 去空白、去重、保序。
     */
    private fun splitList(raw: String): List<String> =
        raw.split(',', '，', ';', '；', '\n', '\r')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    /** 枚举型设置统一归一：不认识的旧值/坏值回落到默认值，不让 UI 拿到空串。 */
    private fun normalizeChoice(raw: String?, allowed: List<String>, fallback: String): String {
        val value = raw?.trim().orEmpty()
        return if (value in allowed) value else fallback
    }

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
        const val DEFAULT_INTERVAL_MINUTES = 30
        const val MIN_INTERVAL_MINUTES = 1
        const val MAX_INTERVAL_MINUTES = 1440

        /** 主题三态，对应 FlClash 的「跟随系统 / 浅色 / 深色」。 */
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
        val THEME_MODES = listOf(THEME_SYSTEM, THEME_LIGHT, THEME_DARK)

        /** 底栏两种样式，对应 FlClash「底栏：悬浮 / 固定」。 */
        const val NAV_FLOATING = "floating"
        const val NAV_FIXED = "fixed"
        val NAV_STYLES = listOf(NAV_FLOATING, NAV_FIXED)

        /** 卡片/页面切换动画，对应 FlClash「选项卡动画：淡入 / 滑动」。 */
        const val ANIMATION_FADE = "fade"
        const val ANIMATION_SLIDE = "slide"
        val ANIMATIONS = listOf(ANIMATION_FADE, ANIMATION_SLIDE)

        private const val CONFIG_NAME = "config"
        private const val KEY_GATEWAY = "gateway"
        private const val KEY_ACCOUNT = "account"
        /** 与旧版明文键同名，迁移时直接认它。 */
        private const val KEY_PASSWORD = "password"
        private const val KEY_SUFFIX = "suffix"
        private const val KEY_TERMINAL_TYPE = "terminal_type"
        private const val KEY_INTERVAL_MINUTES = "interval_minutes"
        private const val KEY_GUARD_ENABLED = "guard_enabled"
        private const val KEY_GUARD_SSIDS = "guard_ssids"
        private const val KEY_GUARD_SUBNETS = "guard_subnets"
        private const val KEY_KEEP_ALIVE = "keep_alive"
        private const val KEY_AUTO_START_ON_BOOT = "auto_start_on_boot"
        private const val KEY_PROFILES_AUTO_SWITCH = "profiles_auto_switch"
        private const val KEY_ACTIVE_PROFILE = "active_profile"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_NAV_STYLE = "nav_style"
        private const val KEY_CARD_ANIMATION = "card_animation"

        /** 列表落库/落盘的分隔符，读取时逗号与中文逗号都认。 */
        private const val SEPARATOR = ","
    }
}
