package top.tssplus.stardustflashlink.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import top.tssplus.stardustflashlink.core.AccountSuffix
import top.tssplus.stardustflashlink.core.ProfileBook
import top.tssplus.stardustflashlink.core.ProfileValues
import top.tssplus.stardustflashlink.core.SecretScrubber

/**
 * 配置导入导出（JSON，用 Android 自带的 org.json，不引库）。
 *
 * 铁律：密码永远不出现在导出文件里，导入也绝不读密码；诊断包里的账号还要打码。
 * 导入先全量校验、全部合法才落盘——半套配置比旧配置更让人迷惑。
 */
class ConfigIO(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = Prefs(appContext)
    private val profiles = ProfileStore(appContext)

    fun exportJson(): String = exportJson(maskAccount = false)

    /** 诊断包专用：账号打码后再导出，其余字段与普通导出一致。 */
    fun exportJson(maskAccount: Boolean): String = try {
        val root = JSONObject()
        root.put("gateway", prefs.gateway)
        root.put("account", if (maskAccount) SecretScrubber.maskAccount(prefs.account) else prefs.account)
        root.put("suffix", prefs.suffix)
        root.put("terminalType", prefs.terminalType)
        root.put("intervalMinutes", prefs.intervalMinutes)
        root.put("guardEnabled", prefs.guardEnabled)
        root.put("guardSsids", toArray(prefs.ssidList()))
        root.put("guardSubnets", toArray(prefs.subnetList()))
        root.put("keepAliveEnabled", prefs.keepAliveEnabled)
        root.put("autoStartOnBoot", prefs.autoStartOnBoot)
        root.put("profilesAutoSwitch", prefs.profilesAutoSwitch)
        root.put("activeProfile", prefs.activeProfile)
        root.put("versionName", DeviceInfo.versionName(appContext))
        root.put("profiles", profilesJson(profiles.load()))
        root.toString(2)
    } catch (_: Throwable) {
        "{}"
    }

    /** 返回错误列表，空 = 成功且已落盘。坏 JSON 只报一句，不抛。 */
    fun importJson(text: String): List<String> {
        val root = try {
            JSONObject(text)
        } catch (_: Throwable) {
            return listOf(INVALID_JSON)
        }

        val errors = mutableListOf<String>()

        val gateway = stringOr(root, "gateway", prefs.gateway).trim()
        ProfileRules.validateGateway(gateway)?.let { errors += it }

        val account = stringOr(root, "account", prefs.account).trim()
        val suffixRaw = stringOr(root, "suffix", prefs.suffix).trim()
        val suffix = AccountSuffix.normalize(suffixRaw)
        if (suffixRaw.isNotEmpty() && suffix.isEmpty()) {
            errors += "运营商后缀不合法（只能是空、@yd、@dx、@lt）"
        }

        val terminalType = intOr(root, "terminalType", prefs.terminalType)
        if (terminalType != Prefs.TERMINAL_PC && terminalType != Prefs.TERMINAL_MOBILE) {
            errors += "终端类型只能是 1（电脑）或 2（手机）"
        }

        val interval = intOr(root, "intervalMinutes", prefs.intervalMinutes)
        ProfileRules.validateInterval(interval)?.let { errors += it }

        val guardEnabled = boolOr(root, "guardEnabled", prefs.guardEnabled)
        val hasGuardSsids = root.has("guardSsids") && !root.isNull("guardSsids")
        val hasGuardSubnets = root.has("guardSubnets") && !root.isNull("guardSubnets")
        val guardSsids = ProfileRules.sanitize(listOr(root, "guardSsids", prefs.ssidList()))
        val guardSubnets = ProfileRules.sanitize(listOr(root, "guardSubnets", prefs.subnetList()))
        // 只校验文件里真的出现的字段：本机旧值可能是手改的，不该让一次合法导入被它拖住。
        errors += ProfileRules.validateGuard(
            if (hasGuardSsids) guardSsids else emptyList(),
            if (hasGuardSubnets) guardSubnets else emptyList(),
        )

        val keepAliveEnabled = boolOr(root, "keepAliveEnabled", prefs.keepAliveEnabled)
        val autoStartOnBoot = boolOr(root, "autoStartOnBoot", prefs.autoStartOnBoot)
        val profilesAutoSwitch = boolOr(root, "profilesAutoSwitch", prefs.profilesAutoSwitch)

        val hasProfiles = root.has("profiles") && !root.isNull("profiles")
        var importedBook: ProfileBook? = null
        if (hasProfiles) {
            val raw = root.optJSONArray("profiles")
            if (raw == null) {
                errors += "profiles 必须是数组"
            } else {
                importedBook = validateProfiles(raw, gateway, interval, guardEnabled, errors)
            }
        }

        val activeRaw = stringOr(root, "activeProfile", prefs.activeProfile).trim()
        val book = importedBook
        val activeProfile = when {
            book == null -> activeRaw
            activeRaw.isEmpty() -> ""
            else -> book.find(ProfileBook.normalizeName(activeRaw))?.name.orEmpty()
        }

        if (errors.isNotEmpty()) return errors.distinct()

        // 全部合法才落盘：中途失败会留下半套配置，比不导入更糟。
        prefs.gateway = gateway
        // 账号为空说明这份文件不是从已配置的设备导出的：别把本机账号清空，留着让它还能登录。
        if (account.isNotEmpty()) prefs.account = account
        prefs.suffix = suffixRaw
        prefs.terminalType = terminalType
        prefs.intervalMinutes = interval
        prefs.guardEnabled = guardEnabled
        prefs.guardSsids = guardSsids.joinToString(",")
        prefs.guardSubnets = guardSubnets.joinToString(",")
        prefs.keepAliveEnabled = keepAliveEnabled
        prefs.autoStartOnBoot = autoStartOnBoot
        prefs.profilesAutoSwitch = profilesAutoSwitch
        importedBook?.let { profiles.replaceBook(it) }
        prefs.activeProfile = activeProfile
        return emptyList()
    }

    /** 逐个校验方案：名称/数量交给 :core，值交给 [ProfileRules]；不写盘。 */
    private fun validateProfiles(
        raw: JSONArray,
        fallbackGateway: String,
        fallbackInterval: Int,
        fallbackGuardEnabled: Boolean,
        errors: MutableList<String>,
    ): ProfileBook {
        var book = ProfileBook()
        for (index in 0 until raw.length()) {
            val item = raw.optJSONObject(index)
            if (item == null) {
                errors += "第 " + (index + 1) + " 个方案格式不正确"
                continue
            }
            val name = stringOr(item, "name", "")
            val matchSsids = ProfileRules.sanitize(listOr(item, "matchSsids", emptyList()))
            val valuesObject = item.optJSONObject("values") ?: JSONObject()
            // 方案里的运营商后缀缺省当「不选」（空串）；非空但归一后为空 = 写了非法值，整份拒绝。
            val suffixRaw = stringOr(valuesObject, "suffix", "").trim()
            val suffix = AccountSuffix.normalize(suffixRaw)
            if (suffixRaw.isNotEmpty() && suffix.isEmpty()) {
                val label = name.ifBlank { "第 " + (index + 1) }
                errors += "方案「" + label + "」的运营商后缀不合法（只能是空、@yd、@dx、@lt）"
            }
            val values = ProfileValues(
                gateway = stringOr(valuesObject, "gateway", fallbackGateway).trim(),
                intervalMinutes = intOr(valuesObject, "intervalMinutes", fallbackInterval),
                guardEnabled = boolOr(valuesObject, "guardEnabled", fallbackGuardEnabled),
                guardSsids = ProfileRules.sanitize(listOr(valuesObject, "guardSsids", emptyList())),
                guardSubnets = ProfileRules.sanitize(listOr(valuesObject, "guardSubnets", emptyList())),
                suffix = suffix,
            )
            errors += ProfileRules.validate(values)
            errors += ProfileRules.validateMatch(matchSsids)
            val result = book.upsert(name, values, matchSsids)
            if (result.errors.isEmpty()) {
                book = result.book
            } else {
                errors += result.errors
            }
        }
        return book
    }

    private fun profilesJson(book: ProfileBook): JSONArray {
        val array = JSONArray()
        for (profile in book.entries) {
            val item = JSONObject()
            item.put("name", profile.name)
            item.put("matchSsids", toArray(profile.matchSsids))
            val values = JSONObject()
            values.put("gateway", profile.values.gateway)
            values.put("intervalMinutes", profile.values.intervalMinutes)
            values.put("guardEnabled", profile.values.guardEnabled)
            values.put("guardSsids", toArray(profile.values.guardSsids))
            values.put("guardSubnets", toArray(profile.values.guardSubnets))
            values.put("suffix", profile.values.suffix)
            item.put("values", values)
            array.put(item)
        }
        return array
    }

    private fun toArray(values: List<String>): JSONArray {
        val array = JSONArray()
        for (value in values) array.put(value)
        return array
    }

    private fun stringOr(obj: JSONObject, key: String, fallback: String): String =
        if (!obj.has(key) || obj.isNull(key)) fallback else obj.optString(key, fallback)

    private fun intOr(obj: JSONObject, key: String, fallback: Int): Int =
        if (!obj.has(key) || obj.isNull(key)) fallback else obj.optInt(key, fallback)

    private fun boolOr(obj: JSONObject, key: String, fallback: Boolean): Boolean =
        if (!obj.has(key) || obj.isNull(key)) fallback else obj.optBoolean(key, fallback)

    /** 兼容数组与「逗号/分号/换行分隔的字符串」两种写法，手写配置文件也能导入。 */
    private fun listOr(obj: JSONObject, key: String, fallback: List<String>): List<String> {
        if (!obj.has(key) || obj.isNull(key)) return fallback
        return when (val value = obj.opt(key)) {
            is JSONArray -> {
                val items = ArrayList<String>(value.length())
                for (index in 0 until value.length()) {
                    val item = value.optString(index)
                    if (item.isNotBlank()) items += item
                }
                items
            }
            is String -> value.split(',', '，', ';', '；', '\n', '\r')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            else -> fallback
        }
    }

    companion object {
        private const val INVALID_JSON = "配置文件不是合法 JSON"
    }
}
