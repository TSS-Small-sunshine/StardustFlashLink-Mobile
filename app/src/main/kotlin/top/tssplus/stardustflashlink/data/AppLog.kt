package top.tssplus.stardustflashlink.data

import android.content.Context
import top.tssplus.stardustflashlink.core.SecretScrubber
import top.tssplus.stardustflashlink.runtime.LinkRuntime

/**
 * 进程内日志入口：服务与界面都走这里，不再散落「谁都得记得脱敏」。
 *
 * 两条去向：
 *  1. [LinkRuntime] 的内存缓冲——界面实时看；
 *  2. [LogStore] 的日志文件——进程死了也还在，连接质量指标与诊断包都靠它。
 *
 * 写之前统一过 [SecretScrubber]：TransportException 的 message 可能带完整 URL（含用户密码），
 * 日志页、导出文件、诊断包会把它原样带出去，这是 PC 版 P7-2 真踩过的坑。
 */
object AppLog {

    @Volatile
    private var store: LogStore? = null

    /** Application.onCreate 调用。没调时只写内存，绝不崩。 */
    fun init(context: Context) {
        store = try {
            LogStore(context.applicationContext)
        } catch (_: Throwable) {
            null
        }
    }

    fun log(text: String) = write(LEVEL_INFO, text)

    fun warn(text: String) = write(LEVEL_WARN, text)

    fun error(text: String) = write(LEVEL_ERROR, text)

    private fun write(level: String, text: String) {
        val clean = try {
            SecretScrubber.scrub(text)
        } catch (_: Throwable) {
            text
        }
        try {
            LinkRuntime.log(clean)
        } catch (_: Throwable) {
            // 内存侧异常也不能拖累文件日志。
        }
        try {
            store?.append(level, clean)
        } catch (_: Throwable) {
        }
    }

    private const val LEVEL_INFO = "INFO"
    private const val LEVEL_WARN = "WARN"
    private const val LEVEL_ERROR = "ERROR"
}
