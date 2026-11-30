package top.tssplus.stardustflashlink.data

import android.content.Context
import android.os.Build
import android.os.Process
import top.tssplus.stardustflashlink.core.SecretScrubber
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * 崩溃捕获：装一个默认未捕获异常处理器，崩溃时把堆栈落到 `filesDir/crash/crash-<时间戳>.txt`，
 * 然后**转交给原来的处理器**（系统的崩溃流程与对话框照常，进程也照常被杀）。
 *
 * 为什么自己做：Android 没 root 拿不到 tombstone；用户「闪退」之后我们唯一能拿到的证据
 * 就是这份文件（日志页可经 [LogStore.lastCrashFile] 与 [lastCrashSummary] 读到，也能手动导出）。
 * 没有它，用户报「崩了」我们只能干瞪眼。
 */
object CrashLog {

    private const val DIR_NAME = "crash"
    private const val PREFIX = "crash-"
    private const val SUFFIX = ".txt"
    private const val MAX_FILES = 10
    private const val MAX_CHARS = 64 * 1024
    private const val HEADER_SCAN_LINES = 20

    private const val TYPE_PREFIX = "异常类型："
    private const val MESSAGE_PREFIX = "异常消息："
    private const val STACK_MARKER = "--- 堆栈 ---"

    private const val SUMMARY_MESSAGE_CHARS = 120

    @Volatile
    private var installed = false

    /** 安装处理器；重复调用只装一次（否则同一次崩溃会写多份文件）。 */
    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            installed = true
            val appContext = context.applicationContext
            // 先记住原来的处理器：我们只负责「额外留证据」，不能顶掉系统的崩溃处理。
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler(Handler(appContext, previous))
        }
    }

    /**
     * 最近一次崩溃的摘要，没有则返回 null。
     * 格式：`crash-<时间戳>.txt · <异常类型>: <message 前 120 字>`。
     */
    fun lastCrashSummary(context: Context): String? {
        val file = latestFile(context.applicationContext) ?: return null
        return try {
            var type = ""
            var message = ""
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                var scanned = 0
                while (scanned < HEADER_SCAN_LINES) {
                    val line = reader.readLine() ?: break
                    scanned++
                    when {
                        line.startsWith(TYPE_PREFIX) -> type = line.removePrefix(TYPE_PREFIX).trim()
                        line.startsWith(MESSAGE_PREFIX) -> message = line.removePrefix(MESSAGE_PREFIX).trim()
                        line.startsWith(STACK_MARKER) -> break
                    }
                }
            }
            val head = when {
                type.isEmpty() -> "未知异常"
                message.isEmpty() -> type
                else -> type + ": " + message.take(SUMMARY_MESSAGE_CHARS)
            }
            file.name + " · " + head
        } catch (_: Throwable) {
            null
        }
    }

    /** 最近的崩溃文件（时间戳文件名倒序第一个）；没有返回 null。供 [LogStore] 展示/导出。 */
    internal fun latestFile(context: Context): File? =
        crashFiles(context).maxByOrNull { it.name }

    private fun crashFiles(context: Context): List<File> {
        val dir = File(context.filesDir, DIR_NAME)
        val files = dir.listFiles() ?: return emptyList()
        return files.filter { it.isFile && it.name.startsWith(PREFIX) && it.name.endsWith(SUFFIX) }
    }

    private fun writeCrash(context: Context, thread: Thread, error: Throwable) {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.isDirectory) dir.mkdirs()
        val now = Date()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(now)
        val file = File(dir, PREFIX + stamp + SUFFIX)

        val raw = buildString {
            appendLine("时间：" + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(now))
            appendLine("线程：" + thread.name)
            appendLine(TYPE_PREFIX + error.javaClass.name)
            appendLine(MESSAGE_PREFIX + (error.message ?: "").replace('\r', ' ').replace('\n', ' '))
            appendLine("机型：" + Build.MANUFACTURER + " " + Build.MODEL)
            appendLine("Android：" + Build.VERSION.RELEASE + "（API " + Build.VERSION.SDK_INT + "）")
            appendLine("App：" + DeviceInfo.versionName(context))
            appendLine(STACK_MARKER)
            val writer = StringWriter()
            error.printStackTrace(PrintWriter(writer))
            append(writer.toString())
        }
        // 逐行脱敏：SecretScrubber.scrub 会把换行压成空格，整段丢进去堆栈就糊成一行了。
        val clean = raw.lineSequence()
            .joinToString("\n") { SecretScrubber.scrub(it) }
            .take(MAX_CHARS)
        file.writeText(clean, Charsets.UTF_8)
        prune(dir)
    }

    /** 按文件名（时间戳固定宽度）倒序保留最近 [MAX_FILES] 份，多余的删掉。 */
    private fun prune(dir: File) {
        val files = dir.listFiles() ?: return
        files.asSequence()
            .filter { it.isFile && it.name.startsWith(PREFIX) && it.name.endsWith(SUFFIX) }
            .sortedByDescending { it.name }
            .drop(MAX_FILES)
            .forEach { deleteQuietly(it) }
    }

    private fun deleteQuietly(file: File) {
        try {
            if (file.exists()) file.delete()
        } catch (_: Throwable) {
        }
    }

    private class Handler(
        private val context: Context,
        private val previous: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {

        override fun uncaughtException(thread: Thread, error: Throwable) {
            try {
                writeCrash(context, thread, error)
            } catch (_: Throwable) {
                // 崩溃路径里再抛异常毫无意义：宁可丢证据也不能卡住系统崩溃流程。
            }
            if (previous != null && previous !== this) {
                previous.uncaughtException(thread, error)
            } else {
                // 没有原处理器可转交：自己按系统默认行为杀掉进程，别让 App 卡在半死状态。
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }
}
