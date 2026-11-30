package top.tssplus.stardustflashlink.core

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** 一条带时间戳的日志事件。[tag] 为空串表示旧格式（2.0.2.0 之前没有来源标记）。 */
data class LogEvent(
    val atMillis: Long,
    val level: String,
    val tag: String,
    val text: String,
)

/**
 * 日志行格式：`[yyyy-MM-dd HH:mm:ss] [LEVEL] [TAG] text`；tag 为空时退化成老格式 `[ts] [LEVEL] text`。
 *
 * 为什么要 tag：日志页要能按 NET / SERVICE / UI 过滤，不用去猜文本内容；
 * 2.0.2.0 之前的日志文件没有这一列，[parse] 必须继续认（否则用户升级后历史日志全变坏行）。
 *
 * 为什么把格式固定在这里：LinkMetrics 完全靠日志行推导指标（PC metrics.py 同思路），
 * 格式一旦被各处拼字符串拼歪，指标就会静默归零 —— 所以写入和解析共用同一份 pattern，
 * 且解析对坏行返回 null。
 */
object LogEvents {

    private const val TIMESTAMP_PATTERN = "yyyy-MM-dd HH:mm:ss"
    private val FORMATTER = DateTimeFormatter.ofPattern(TIMESTAMP_PATTERN)

    private const val TS = "(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2})"
    private const val LEVEL = "([^\\[\\]\\r\\n]+)"
    private const val TAG = "([^\\[\\]\\r\\n]+)"

    /** 新格式：多一段 `[TAG] `。先试它，再退回老格式。 */
    private val LINE_TAGGED = Regex("""^\[$TS\] \[$LEVEL\] \[$TAG\] (.*)$""")

    /** 老格式（2.0.2.0 之前的日志文件）。 */
    private val LINE_PLAIN = Regex("""^\[$TS\] \[$LEVEL\] (.*)$""")

    /**
     * 写一行带来源 tag 的日志。
     *
     * tag 里的 `[` / `]` 与换行会被去掉：tag 是代码里的自造常量，但一旦把行格式撑坏，
     * 整条日志（连同指纹里的登录走向）都会被当成坏行跳过 —— 宁可少一个字符也不能破坏可解析性。
     */
    fun format(atMillis: Long, level: String, tag: String, text: String): String {
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(atMillis), ZoneId.systemDefault())
        val oneLine = text.replace('\r', ' ').replace('\n', ' ')
        val head = "[" + FORMATTER.format(at) + "] [" + level + "] "
        val safeTag = sanitizeTag(tag)
        return if (safeTag.isEmpty()) head + oneLine else head + "[" + safeTag + "] " + oneLine
    }

    /** 旧签名：等价 tag = 空串，老调用点不用一次性全改。 */
    fun format(atMillis: Long, level: String, text: String): String = format(atMillis, level, "", text)

    /**
     * 解析一行日志；时间戳/格式不对返回 null（调用方跳过即可），绝不抛。
     *
     * 先按新格式试（带 `[TAG]`），失败再按老格式。固有歧义：老日志的**正文**若恰好以 `[X] ` 开头，
     * 会被读成 tag —— 2.0.2.0 之前的日志正文没有这种形态（都是「开始检查…」这类纯文本），可以接受。
     */
    fun parse(line: String?): LogEvent? {
        val raw = line?.removeSuffix("\r") ?: return null

        LINE_TAGGED.matchEntire(raw)?.let { match ->
            val at = parseTimestamp(match.groupValues[1]) ?: return null
            return LogEvent(at, match.groupValues[2], match.groupValues[3], match.groupValues[4])
        }
        LINE_PLAIN.matchEntire(raw)?.let { match ->
            val at = parseTimestamp(match.groupValues[1]) ?: return null
            return LogEvent(at, match.groupValues[2], "", match.groupValues[3])
        }
        return null
    }

    private fun parseTimestamp(text: String): Long? = try {
        LocalDateTime.parse(text, FORMATTER)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }

    private fun sanitizeTag(tag: String): String =
        tag.replace('\r', ' ').replace('\n', ' ').replace("[", "").replace("]", "").trim()
}
