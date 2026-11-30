package top.tssplus.stardustflashlink.data

import android.content.Context
import android.util.Log
import top.tssplus.stardustflashlink.core.SecretScrubber
import top.tssplus.stardustflashlink.runtime.LinkRuntime
import java.io.PrintWriter
import java.io.StringWriter

/**
 * 进程内日志入口：服务与界面都走这里，不再散落「谁都得记得脱敏」。
 *
 * 三路输出：
 *  1. [LinkRuntime] 的内存缓冲——界面实时看；
 *  2. [LogStore] 的结构化日志文件——进程死了也还在，连接质量指标与诊断包都靠它；
 *  3. logcat（tag [TAG]）——真机排障 `adb logcat -s StardustFlashLink` 直接看，
 *     不用先导出日志再分析。这一条是用户报「连不上」时最省事的证据链。
 *
 * 写之前统一过 [SecretScrubber]：TransportException 的 message 可能带完整 URL（含用户密码），
 * 日志页、导出文件、诊断包会把它原样带出去，这是 PC 版 P7-2 真踩过的坑。
 *
 * tag 约定：模块名（NET / SERVICE / UI / CONFIG / CRASH 等），空串表示沿用旧的无 tag 语义。
 */
object AppLog {

    @Volatile
    private var store: LogStore? = null

    /** Application.onCreate 调用。没调时只写内存 + logcat，绝不崩。 */
    fun init(context: Context) {
        store = try {
            LogStore(context.applicationContext)
        } catch (_: Throwable) {
            null
        }
    }

    /** 兼容旧调用（无 tag）。 */
    fun log(text: String) = write(LEVEL_INFO, "", text)

    fun warn(text: String) = write(LEVEL_WARN, "", text)

    fun error(text: String) = write(LEVEL_ERROR, "", text)

    fun log(tag: String, text: String) = write(LEVEL_INFO, tag, text)

    fun warn(tag: String, text: String) = write(LEVEL_WARN, tag, text)

    fun error(tag: String, text: String) = write(LEVEL_ERROR, tag, text)

    /**
     * 记一次异常：text + 异常类型/message/完整堆栈（脱敏），整体限长 [MAX_THROWABLE_CHARS]（8 KB）。
     * 为什么连堆栈一起写：真机日志里只剩一句「空指针」根本没法定位，堆栈才是证据。
     */
    fun logThrowable(tag: String, text: String, t: Throwable) {
        val detail = try {
            buildThrowableText(text, t)
        } catch (_: Throwable) {
            text
        }
        // 先脱敏再截断：8 KB 说的是**最终落盘长度**；写文件时还会再过一次 scrub（幂等）。
        val cleaned = try {
            scrub(detail)
        } catch (_: Throwable) {
            detail
        }
        write(LEVEL_ERROR, tag, cleaned.take(MAX_THROWABLE_CHARS))
    }

    private fun write(level: String, tag: String, text: String) {
        val cleanTag = scrub(tag).trim()
        val cleanText = scrub(text)
        val prefixed = if (cleanTag.isEmpty()) cleanText else "[" + cleanTag + "] " + cleanText
        try {
            LinkRuntime.log(prefixed)
        } catch (_: Throwable) {
            // 内存侧异常也不能拖累文件日志。
        }
        try {
            store?.append(level, cleanTag, cleanText)
        } catch (_: Throwable) {
        }
        // logcat：真机排障的主通道（日志文件在应用私有目录，没 root 拿不到）。
        try {
            when (level) {
                LEVEL_ERROR -> Log.e(TAG, prefixed)
                LEVEL_WARN -> Log.w(TAG, prefixed)
                else -> Log.i(TAG, prefixed)
            }
        } catch (_: Throwable) {
        }
    }

    private fun buildThrowableText(text: String, t: Throwable): String {
        val builder = StringBuilder()
        builder.append(text.ifBlank { "异常" })
        builder.append(" | ").append(t.javaClass.name)
        val message = t.message
        if (!message.isNullOrBlank()) builder.append(": ").append(message)
        builder.append(" | ")
        val writer = StringWriter()
        t.printStackTrace(PrintWriter(writer))
        builder.append(writer.toString())
        return builder.toString()
    }

    private fun scrub(text: String): String = try {
        SecretScrubber.scrub(text)
    } catch (_: Throwable) {
        text
    }

    /** logcat tag：`adb logcat -s StardustFlashLink`。 */
    const val TAG = "StardustFlashLink"

    /** 单条异常日志的字符上限（8 KB）；堆栈超长时保留开头的异常链与第一批帧。 */
    private const val MAX_THROWABLE_CHARS = 8 * 1024

    private const val LEVEL_INFO = "INFO"
    private const val LEVEL_WARN = "WARN"
    private const val LEVEL_ERROR = "ERROR"
}
