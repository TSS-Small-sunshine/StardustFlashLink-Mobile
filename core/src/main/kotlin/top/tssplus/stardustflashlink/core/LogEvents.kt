package top.tssplus.stardustflashlink.core

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** 一条带时间戳的日志事件。 */
data class LogEvent(val atMillis: Long, val level: String, val text: String)

/**
 * 日志行格式：[yyyy-MM-dd HH:mm:ss] [LEVEL] text。
 *
 * 为什么把格式固定在这里：LinkMetrics 完全靠日志行推导指标（PC metrics.py 同思路），
 * 而日志文件还要能被导出、被用户自己看。格式一旦被各处拼字符串拼歪，
 * 指标就会静默归零 —— 所以写入和解析共用同一份 pattern，且解析对坏行返回 null。
 */
object LogEvents {

    private const val TIMESTAMP_PATTERN = "yyyy-MM-dd HH:mm:ss"
    private val FORMATTER = DateTimeFormatter.ofPattern(TIMESTAMP_PATTERN)

    private val LINE = Regex("""^\[(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})\] \[([^\[\]\r\n]+)\] (.*)$""")

    /** 写一行日志。文本里的换行压成空格：一条日志占一行是后续解析的前提。 */
    fun format(atMillis: Long, level: String, text: String): String {
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(atMillis), ZoneId.systemDefault())
        val oneLine = text.replace('\r', ' ').replace('\n', ' ')
        return "[" + FORMATTER.format(at) + "] [" + level + "] " + oneLine
    }

    /** 解析一行日志；时间戳/格式不对返回 null（调用方跳过即可），绝不抛。 */
    fun parse(line: String?): LogEvent? {
        val raw = line?.removeSuffix("\r") ?: return null
        val match = LINE.matchEntire(raw) ?: return null
        val atMillis = try {
            LocalDateTime.parse(match.groupValues[1], FORMATTER)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        } catch (_: DateTimeParseException) {
            return null
        }
        return LogEvent(atMillis, match.groupValues[2], match.groupValues[3])
    }
}

