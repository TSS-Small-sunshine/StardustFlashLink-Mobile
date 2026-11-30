package top.tssplus.stardustflashlink.data

import android.content.Context
import top.tssplus.stardustflashlink.core.LogEvents
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 一条结构化日志（data 层对外查询结果）。
 *
 * 为什么不直接用 core 的 LogEvent：runtime 包里已有 `LogLine(atMillis, text)`，
 * 而 data 层的查询结果要带 level/tag，两份模型分开命名，谁也不会误用错的那个。
 */
data class LogEntry(val atMillis: Long, val level: String, val tag: String, val text: String)

/**
 * 文件日志：`filesDir/logs/sfl.log`，单文件 512 KB 封顶，最多 3 份归档（sfl.log.1/.2/.3）。
 *
 * 为什么自己写轮转：项目硬约束不引第三方，java.util.logging.FileHandler 又不好控制大小与文件名；
 * 需求只有「单文件封顶 + 固定份数」，几十行比一个依赖划算。
 *
 * 行格式只有一处定义——:core 的 [LogEvents]：写用 format、读用 parse。
 * [top.tssplus.stardustflashlink.core.LinkMetrics] 也靠它反解指标，data 层绝不能再拼一份格式，
 * 否则格式漂移时指标会静默归零。
 */
class LogStore(context: Context) {

    // 服务循环与界面可能各自 new 一个实例读写同一批文件，所以锁放在 companion 里共用（见 LOCK）。
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, DIR_NAME)

    fun append(level: String, tag: String, text: String) {
        val bytes = (formatLine(level, tag, text) + "\n").toByteArray(Charsets.UTF_8)
        synchronized(LOCK) {
            try {
                ensureDir()
                if (baseFile.length() + bytes.size > MAX_BYTES) rotateLocked()
                FileOutputStream(baseFile, true).use { it.write(bytes) }
            } catch (_: Throwable) {
                // 落盘失败（磁盘满 / 权限异常）绝不能影响登录主流程。
            }
        }
    }

    /** 兼容旧调用（无 tag）：等价于 tag 为空串。 */
    fun append(level: String, text: String) = append(level, "", text)

    /**
     * 最后 [limit] 条结构化日志，老→新。
     * 每个查询入口都只读一次文件再映射，不做「读一遍拿字符串、再读一遍解析」这种重复 IO。
     */
    fun recent(limit: Int = 500): List<LogEntry> = readTail(limit)

    /** 最后 [limit] 条原始文件行（老→新）。给还没迁移到 [LogEntry] 的调用点过渡用。 */
    fun recentLines(limit: Int = 500): List<String> {
        if (limit <= 0) return emptyList()
        return synchronized(LOCK) { readLines(baseFile).takeLast(limit) }
    }

    /**
     * 结构化查询。level/tag/keyword 为 null（或空串）= 不筛；结果老→新，取最新 [limit] 条。
     * 查询跨全部归档：用户要找的往往是「昨天那次掉线」，只看当前文件会漏。
     */
    fun query(level: String?, tag: String?, keyword: String?, limit: Int = 500): List<LogEntry> {
        if (limit <= 0) return emptyList()
        val wantLevel = level?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val wantTag = tag?.trim()?.takeIf { it.isNotEmpty() }
        val keywordText = keyword?.trim()?.takeIf { it.isNotEmpty() }
        val entries = synchronized(LOCK) { allLinesLocked() }.mapNotNull(::toEntry)
        val matched = entries.filter { entry ->
            (wantLevel == null || entry.level.uppercase() == wantLevel) &&
                (wantTag == null || entry.tag.equals(wantTag, ignoreCase = true)) &&
                (
                    keywordText == null ||
                        entry.text.contains(keywordText, ignoreCase = true) ||
                        entry.tag.contains(keywordText, ignoreCase = true)
                    )
        }
        return matched.takeLast(limit)
    }

    /** sfl.log.3 → .2 → .1 → sfl.log，老→新（指标推导要按时间顺序看）。 */
    fun allLines(): List<String> = synchronized(LOCK) { allLinesLocked() }

    fun clear() {
        synchronized(LOCK) {
            try {
                dir.listFiles()?.forEach { deleteQuietly(it) }
            } catch (_: Throwable) {
            }
        }
    }

    fun sizeBytes(): Long = synchronized(LOCK) {
        try {
            var total = 0L
            for (i in 1..MAX_BACKUPS) total += archive(i).length()
            total + baseFile.length()
        } catch (_: Throwable) {
            0L
        }
    }

    /** 当前文件行数（流式数，不把整份文件读成 List，也不为统计再读第二遍）。 */
    fun lineCount(): Int = synchronized(LOCK) {
        try {
            if (!baseFile.isFile) {
                0
            } else {
                baseFile.bufferedReader(Charsets.UTF_8).use { reader ->
                    var count = 0
                    while (reader.readLine() != null) count++
                    count
                }
            }
        } catch (_: Throwable) {
            0
        }
    }

    /** 最近一次崩溃文件（没有返回 null）；日志页「上次崩溃」入口用。 */
    fun lastCrashFile(): File? = CrashLog.latestFile(appContext)

    /**
     * 导出到缓存目录再返回：分享时原文件还在被服务追加，直接分享会读到写了一半的尾部。
     * 失败也返回一个（可能是空的）文件——调用方只需要一个可分享的路径。
     */
    fun exportFile(): File {
        val target = File(appContext.cacheDir, "logs-" + timestamp() + ".txt")
        try {
            val text = allLines().joinToString("\n")
            target.writeText(if (text.isEmpty()) "" else text + "\n", Charsets.UTF_8)
        } catch (_: Throwable) {
        }
        return target
    }

    /** 诊断包：日志 + 脱敏配置 + 设备信息。密码绝不进包，账号打码。 */
    fun diagnosticsZip(): File {
        val target = File(appContext.cacheDir, "sfl-diagnostics-" + timestamp() + ".zip")
        try {
            ZipOutputStream(FileOutputStream(target)).use { zip ->
                writeEntry(zip, "log.txt", allLines().joinToString("\n"))
                writeEntry(zip, "config.json", ConfigIO(appContext).exportJson(maskAccount = true))
                writeEntry(zip, "device.txt", DeviceInfo.summary(appContext))
            }
        } catch (_: Throwable) {
        }
        return target
    }

    /** 只读当前文件的尾部，一次读取一次解析。 */
    private fun readTail(limit: Int): List<LogEntry> {
        if (limit <= 0) return emptyList()
        return synchronized(LOCK) {
            readLines(baseFile).takeLast(limit).mapNotNull(::toEntry)
        }
    }

    private fun toEntry(line: String): LogEntry? {
        val event = LogEvents.parse(line) ?: return null
        return LogEntry(event.atMillis, event.level, event.tag, event.text)
    }

    private fun allLinesLocked(): List<String> {
        val lines = ArrayList<String>()
        for (i in MAX_BACKUPS downTo 1) lines += readLines(archive(i))
        lines += readLines(baseFile)
        return lines
    }

    private fun formatLine(level: String, tag: String, text: String): String = try {
        LogEvents.format(System.currentTimeMillis(), level, tag, text)
    } catch (_: Throwable) {
        // 格式器是纯函数，理论上不会抛；真出错也不能因为日志把调用点带崩。
        "[" + level + "] " + (if (tag.isEmpty()) "" else "[" + tag + "] ") + text
    }

    private fun readLines(file: File): List<String> = try {
        if (file.isFile) file.readLines(Charsets.UTF_8) else emptyList()
    } catch (_: Throwable) {
        emptyList()
    }

    private fun ensureDir() {
        if (!dir.isDirectory) dir.mkdirs()
    }

    private val baseFile: File
        get() = File(dir, BASE_NAME)

    private fun archive(index: Int): File = File(dir, BASE_NAME + "." + index)

    /** 调用方必须持锁。删 .3，再把 .2→.3、.1→.2、base→.1。 */
    private fun rotateLocked() {
        deleteQuietly(archive(MAX_BACKUPS))
        for (i in MAX_BACKUPS - 1 downTo 1) {
            val from = archive(i)
            if (from.isFile) {
                val to = archive(i + 1)
                deleteQuietly(to)
                from.renameTo(to)
            }
        }
        if (baseFile.isFile) {
            val to = archive(1)
            deleteQuietly(to)
            baseFile.renameTo(to)
        }
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write((if (text.isEmpty()) "" else text + "\n").toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun deleteQuietly(file: File) {
        try {
            if (file.exists()) file.delete()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private val LOCK = Any()

        private const val DIR_NAME = "logs"
        private const val BASE_NAME = "sfl.log"
        private const val MAX_BYTES = 512L * 1024L
        private const val MAX_BACKUPS = 3

        private fun timestamp(): String =
            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    }
}
