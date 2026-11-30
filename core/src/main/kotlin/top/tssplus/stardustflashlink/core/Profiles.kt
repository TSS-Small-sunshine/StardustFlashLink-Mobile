package top.tssplus.stardustflashlink.core

/**
 * 一套方案里装的「位置相关字段」快照。
 *
 * 为什么不含账号密码：凭据在哪儿都一样，PC 版（profiles.py）明确把密码排除在方案之外 ——
 * 方案只是给「教室 / 宿舍 / 家里」一键切换网络相关设置，让密码跟着方案扩散纯属扩大泄露面。
 */
data class ProfileValues private constructor(
    val gateway: String = "",
    val suffix: String = "",
    val intervalMinutes: Int = 30,
    val guardEnabled: Boolean = false,
    val guardSsids: List<String> = emptyList(),
    val guardSubnets: List<String> = emptyList(),
) {
    companion object {
        /**
         * 唯一对外构造入口（主构造私有只是为了在构造时把 [suffix] 归一）。
         *
         * 为什么不用 init 里改：data class 要求主构造参数都是 val/var，而 val 在 init 里改不了。
         * 后缀属于「位置相关字段」（宿舍走运营商、校园内直连），脏值绝不能进方案，
         * 否则切换方案时会被拼进 user_account（见 docs/认证协议.md 的账号规则）。
         */
        operator fun invoke(
            gateway: String = "",
            suffix: String = "",
            intervalMinutes: Int = 30,
            guardEnabled: Boolean = false,
            guardSsids: List<String> = emptyList(),
            guardSubnets: List<String> = emptyList(),
        ): ProfileValues = ProfileValues(
            gateway = gateway,
            suffix = AccountSuffix.normalize(suffix),
            intervalMinutes = intervalMinutes,
            guardEnabled = guardEnabled,
            guardSsids = guardSsids,
            guardSubnets = guardSubnets,
        )
    }
}

/**
 * 一个命名方案。
 *
 * matchSsids 非空 = 自动方案：服务每轮按当前 Wi-Fi 名匹配，命中就自动切过去；
 * 空 = 手动方案：只在用户点「应用」时生效（PC profiles.py 的两种方案同语义）。
 */
data class Profile(
    val name: String,
    val values: ProfileValues,
    val matchSsids: List<String> = emptyList(),
) {
    /** 是否是自动方案（填了匹配 Wi-Fi 名）。 */
    val isAuto: Boolean
        get() = matchSsids.isNotEmpty()
}

/** upsert / 删除这类写操作的结果。errors 非空表示没写成功，[book] 保持原样。 */
data class ProfileOpResult(val book: ProfileBook, val errors: List<String> = emptyList())

/**
 * 方案集。不可变：所有写操作返回新对象，调用方（ProfileStore）负责持久化。
 *
 * 上限与命名规则照搬 PC 版：最多 12 个方案、名字 ≤24 字符、不含路径/通配字符 ——
 * 方案名会被写进配置文件、日志与界面，这层校验挡掉「名字把格式搞坏」的输入。
 */
class ProfileBook(val entries: List<Profile> = emptyList()) {

    val size: Int
        get() = entries.size

    fun find(name: String): Profile? = entries.firstOrNull { it.name == name }

    /**
     * 新增或覆盖同名方案。覆盖时保持原有位置（界面顺序不跳），且不触碰其它方案。
     * 方案名非法 / 已满 [MAX_PROFILES] 个时返回错误，book 原样返回。
     */
    fun upsert(name: String, values: ProfileValues, matchSsids: List<String>): ProfileOpResult {
        val normalized = normalizeName(name)
        if (normalized.isEmpty()) {
            return ProfileOpResult(
                this,
                listOf("方案名不合法（1-" + MAX_NAME_LEN + " 个字符，不能含路径字符或换行）"),
            )
        }
        val profile = Profile(normalized, values, normalizeSsids(matchSsids))
        val index = entries.indexOfFirst { it.name == normalized }
        if (index >= 0) {
            val copy = entries.toMutableList()
            copy[index] = profile
            return ProfileOpResult(ProfileBook(copy))
        }
        if (entries.size >= MAX_PROFILES) {
            return ProfileOpResult(this, listOf("方案数量已达上限（" + MAX_PROFILES + " 个）"))
        }
        return ProfileOpResult(ProfileBook(entries + profile))
    }

    /** 删除方案；不存在时返回内容等价的 book（调用方无需判空）。 */
    fun delete(name: String): ProfileBook = ProfileBook(entries.filterNot { it.name == name })

    /** 按当前 Wi-Fi 名挑自动方案（大小写不敏感）；空 SSID 或没命中返回 null。 */
    fun pickBySsid(ssid: String): Profile? {
        val want = ssid.trim()
        if (want.isEmpty()) return null
        return entries.firstOrNull { profile ->
            profile.matchSsids.any { it.equals(want, ignoreCase = true) }
        }
    }

    companion object {
        const val MAX_PROFILES = 12
        const val MAX_NAME_LEN = 24

        /** 方案名会被写进配置文件和日志，路径字符/通配符混进来只会让数据不可维护。 */
        private val BAD_CHARS = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')

        /**
         * 方案名归一化：去首尾空白、把内部连续空白压成一个空格。
         * 含换行或非法字符、为空、超长时返回空串（调用方据此报错）。
         */
        fun normalizeName(raw: String): String {
            if (raw.any { it == '\n' || it == '\r' }) return ""
            val name = raw.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }.joinToString(" ")
            if (name.isEmpty() || name.length > MAX_NAME_LEN) return ""
            if (name.any { it in BAD_CHARS }) return ""
            return name
        }

        /** 匹配 Wi-Fi 名归一：去空白、去空项、大小写不敏感去重（上限 20 条，与 PC 一致）。 */
        private fun normalizeSsids(raw: List<String>): List<String> {
            val out = mutableListOf<String>()
            val seen = mutableSetOf<String>()
            for (item in raw) {
                val value = item.trim()
                if (value.isEmpty()) continue
                if (!seen.add(value.lowercase())) continue
                out += value
                if (out.size >= MAX_MATCH_SSIDS) break
            }
            return out
        }

        private const val MAX_MATCH_SSIDS = 20
    }
}

