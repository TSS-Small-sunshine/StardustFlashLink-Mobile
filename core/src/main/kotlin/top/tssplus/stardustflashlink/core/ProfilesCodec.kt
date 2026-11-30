package top.tssplus.stardustflashlink.core

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 方案集与文本互转。一行一个方案，字段用 TAB 分隔，字段值再做 URL 编码。
 *
 * 为什么自带格式而不用 JSON：core 是纯 JVM 模块，不引第三方库；
 * 手写 JSON 解析器在「值里带引号/换行」时极易出错。TAB + 百分号编码只要保证
 * 「值里不出现 TAB 和换行」就能无条件切开，规则简单到可以穷举单测。
 *
 * 约定：encode 绝不抛（某行编码失败就跳过）；decode 对坏行/坏字段一律跳过，绝不抛 ——
 * 配置文件被外部改坏时，宁可少一个方案，也不能让 App 起不来。
 */
object ProfilesCodec {

    private const val FIELD_SEP = "\t"
    private const val LIST_SEP = ","

    /** 2.0.2.0 起多一列 suffix；老版本存的是 7 列，decode 两种都要认。 */
    private const val NEW_FIELD_COUNT = 8
    private const val OLD_FIELD_COUNT = 7

    /** 方案集 → 多行文本；空方案集编码为空串。 */
    fun encode(book: ProfileBook): String = book.entries
        .mapNotNull { profile -> runCatching { encodeLine(profile) }.getOrNull() }
        .joinToString("\n")

    /**
     * 多行文本 → 方案集；null/空文本得到空方案集，坏行跳过，
     * 最多收 [ProfileBook.MAX_PROFILES] 个（与 upsert 的上限保持一致）。
     */
    fun decode(text: String?): ProfileBook {
        if (text.isNullOrBlank()) return ProfileBook()
        val out = mutableListOf<Profile>()
        for (line in text.split('\n')) {
            if (out.size >= ProfileBook.MAX_PROFILES) break
            val profile = runCatching { decodeLine(line) }.getOrNull() ?: continue
            out += profile
        }
        return ProfileBook(out)
    }

    /**
     * 字段顺序：名字、网关、**运营商后缀**、间隔、守卫开关、守卫 SSID、守卫网段、自动匹配 SSID。
     * suffix 紧跟网关（同属「位置相关字段」），放在固定位置，旧版本读到时因为列数不符会整体跳过。
     */
    private fun encodeLine(profile: Profile): String = listOf(
        enc(profile.name),
        enc(profile.values.gateway),
        // 正常构造已归一；这里再兜一次，防止 copy() 绕过构造入口把脏值写进方案文件。
        enc(AccountSuffix.normalize(profile.values.suffix)),
        profile.values.intervalMinutes.toString(),
        if (profile.values.guardEnabled) "1" else "0",
        encList(profile.values.guardSsids),
        encList(profile.values.guardSubnets),
        encList(profile.matchSsids),
    ).joinToString(FIELD_SEP)

    private fun decodeLine(line: String): Profile? {
        val raw = line.removeSuffix("\r")
        if (raw.isEmpty()) return null
        val fields = raw.split(FIELD_SEP)
        if (fields.size != NEW_FIELD_COUNT && fields.size != OLD_FIELD_COUNT) return null

        // 旧格式没有 suffix 列，后面所有列左移一位；用 shift 统一按下标取，避免两套分支复制粘贴。
        val hasSuffix = fields.size == NEW_FIELD_COUNT
        val shift = if (hasSuffix) 1 else 0
        val suffix = if (hasSuffix) dec(fields[2]) else ""

        val name = dec(fields[0]).trim()
        if (name.isEmpty()) return null
        val interval = fields[2 + shift].toIntOrNull() ?: return null
        val guardEnabled = when (fields[3 + shift]) {
            "1", "true" -> true
            "0", "false" -> false
            else -> return null
        }
        return Profile(
            name = name,
            values = ProfileValues(
                gateway = dec(fields[1]),
                // 非法后缀由 ProfileValues 构造统一降级为空串；这里不做判断，保持单一归一入口。
                suffix = suffix,
                intervalMinutes = interval,
                guardEnabled = guardEnabled,
                guardSsids = decList(fields[4 + shift]),
                guardSubnets = decList(fields[5 + shift]),
            ),
            matchSsids = decList(fields[6 + shift]),
        )
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun dec(value: String): String = URLDecoder.decode(value, "UTF-8")

    private fun encList(values: List<String>): String = values.joinToString(LIST_SEP) { enc(it) }

    /** 空字段 = 空列表；列表元素编码时用 LIST_SEP 连接，所以这里逐个解。 */
    private fun decList(field: String): List<String> =
        if (field.isEmpty()) emptyList() else field.split(LIST_SEP).map { dec(it) }
}

