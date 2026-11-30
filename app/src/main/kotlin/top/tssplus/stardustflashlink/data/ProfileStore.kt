package top.tssplus.stardustflashlink.data

import android.content.Context
import top.tssplus.stardustflashlink.core.AccountSuffix
import top.tssplus.stardustflashlink.core.ProfileBook
import top.tssplus.stardustflashlink.core.ProfileValues
import top.tssplus.stardustflashlink.core.ProfilesCodec

/**
 * 多方案存储。
 *
 * 序列化交给 :core 的 [ProfilesCodec]（一行一个方案、字段百分号编码），这里只负责
 * 「读出来 → 改 → 写回去」，以及套用方案时与 [Prefs] 的联动。
 *
 * 方案只存位置相关字段（网关/间隔/守卫白名单），账号密码永远不进方案：
 * 换位置不该换身份，也不该让方案文件成为第二个凭据泄漏面。
 */
class ProfileStore(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences(PROFILES_NAME, Context.MODE_PRIVATE)

    private val prefs = Prefs(context.applicationContext)

    fun load(): ProfileBook = ProfilesCodec.decode(sp.getString(KEY_BOOK, ""))

    /**
     * 新建或更新方案。返回错误列表，空 = 成功。
     * 名称非法 / 超过上限由 :core 的 [ProfileBook] 判，值与 SSID 白名单由 [ProfileRules] 判。
     */
    fun upsert(name: String, values: ProfileValues, matchSsids: List<String>): List<String> {
        val ssids = ProfileRules.sanitize(matchSsids)
        // 名称与值一起校验、错误一起返回：否则用户改完值才看到名字也有问题，要多点两次。
        val valueErrors = ProfileRules.validate(values) + ProfileRules.validateMatch(ssids)
        val result = load().upsert(name, values, ssids)
        val errors = (valueErrors + result.errors).distinct()
        if (errors.isNotEmpty()) return errors
        save(result.book)
        return emptyList()
    }

    fun delete(name: String): Boolean {
        val key = ProfileBook.normalizeName(name)
        val book = load()
        if (book.find(key) == null) return false
        save(book.delete(key))
        // 删掉的正好是当前方案：activeProfile 必须跟着清，否则界面会显示一个不存在的方案。
        if (prefs.activeProfile == key) prefs.activeProfile = ""
        return true
    }

    /** 套用方案：把方案里的位置字段写进 [Prefs]，并记成当前方案。 */
    fun activate(name: String): Boolean {
        val profile = load().find(ProfileBook.normalizeName(name)) ?: return false
        prefs.applyProfile(profile.values, profile.name)
        return true
    }

    /**
     * 换网自动切方案。返回切到的方案名；不切返回 ""。
     * 关掉开关 / SSID 为空 / 没命中 / 已经在这个方案上，都不动作——
     * 「已经在同一方案上」也要挡，否则每轮巡检都会重写一遍 Prefs。
     */
    fun maybeAutoSwitch(currentSsid: String): String {
        if (!prefs.profilesAutoSwitch) return ""
        val ssid = currentSsid.trim()
        if (ssid.isEmpty()) return ""
        val picked = load().pickBySsid(ssid) ?: return ""
        if (picked.name == prefs.activeProfile) return ""
        return if (activate(picked.name)) picked.name else ""
    }

    /**
     * 整本替换，只给配置导入用。
     * 导入语义是「文件里的方案集合就是全部」，逐条 upsert 会留下本机多余的旧方案。
     */
    fun replaceBook(book: ProfileBook) {
        save(book)
    }

    private fun save(book: ProfileBook) {
        sp.edit().putString(KEY_BOOK, ProfilesCodec.encode(book)).apply()
    }

    companion object {
        private const val PROFILES_NAME = "profiles"
        private const val KEY_BOOK = "book"
    }
}

/**
 * 方案字段校验。
 *
 * 放 data 层是因为 :core 的 [ProfileBook] 只管名称/数量，不管「网关能不能用、间隔是否合理」
 * 这类业务约束；[ConfigIO] 导入时复用同一套规则，避免「保存时拦、导入时放」的漏洞。
 */
internal object ProfileRules {

    private val HOST = Regex("^[A-Za-z0-9][A-Za-z0-9.-]{0,62}$")
    /** 只认 IPv4 + 前缀长度：:core 的 NetworkGuard 解析 CIDR 时没有裸 IP 这种写法，填了也等于没填。 */
    private val CIDR = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})/(\\d{1,2})$")

    fun validate(values: ProfileValues): List<String> {
        val errors = mutableListOf<String>()
        validateGateway(values.gateway)?.let { errors += it }
        validateInterval(values.intervalMinutes)?.let { errors += it }
        validateSuffix(values.suffix)?.let { errors += it }
        errors += validateGuard(values.guardSsids, values.guardSubnets)
        return errors
    }

    /** 运营商后缀只能取白名单（空串=不选）；它会被拼进 user_account，不能放任意字符串过去。 */
    fun validateSuffix(raw: String): String? =
        if (raw in AccountSuffix.ALLOWED) null
        else "运营商后缀不合法（只能是空、@yd、@dx、@lt）"

    fun validateGateway(raw: String): String? {
        val gateway = raw.trim()
        return when {
            gateway.isEmpty() -> "网关不能为空"
            !HOST.matches(gateway) -> "网关格式不正确（例如 172.16.80.3）"
            else -> null
        }
    }

    fun validateInterval(minutes: Int): String? =
        if (minutes in Prefs.MIN_INTERVAL_MINUTES..Prefs.MAX_INTERVAL_MINUTES) null
        else "检查间隔必须是 1-1440 分钟"

    fun validateGuard(ssids: List<String>, subnets: List<String>): List<String> {
        val errors = mutableListOf<String>()
        if (ssids.size > MAX_GUARD) errors += "Wi-Fi 白名单最多 20 项"
        if (ssids.any { it.length > MAX_SSID_LEN }) errors += "Wi-Fi 名称最长 32 个字符"
        if (subnets.size > MAX_GUARD) errors += "网段白名单最多 20 项"
        for (subnet in subnets) {
            if (!isSubnet(subnet)) errors += "网段格式不正确（示例：172.16.0.0/12）：" + subnet
        }
        return errors
    }

    fun validateMatch(ssids: List<String>): List<String> {
        val errors = mutableListOf<String>()
        if (ssids.size > MAX_GUARD) errors += "匹配的 Wi-Fi 最多 20 个"
        if (ssids.any { it.length > MAX_SSID_LEN }) errors += "Wi-Fi 名称最长 32 个字符"
        return errors
    }

    /** 去空白、去空串、去重；不改大小写（匹配忽略大小写在 :core 里做）。 */
    fun sanitize(ssids: List<String>): List<String> =
        ssids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun isSubnet(raw: String): Boolean {
        val match = CIDR.matchEntire(raw.trim()) ?: return false
        val octetsOk = match.groupValues.drop(1).take(4)
            .all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
        if (!octetsOk) return false
        return match.groupValues[5].toIntOrNull()?.let { it in 0..32 } == true
    }

    private const val MAX_GUARD = 20
    private const val MAX_SSID_LEN = 32
}
