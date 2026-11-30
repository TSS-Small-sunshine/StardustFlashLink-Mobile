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
 * 文件日志：`filesDir/logs/sfl.log`，单文件 512 KB 封顶，最多 3 份归档（sfl.log.1/.2/.3）。
 *
 * 为什么自己写轮转：项目硬约束不引第三方，java.util.logging.FileHandler 又不好控制大小与文件名；
 * 需求只有「单文件封顶 + 固定份数」，几十行比一个依赖划算。
 *
 * 行格式必须与 :core 的 [LogEvents.format] 完全一致——[top.tssplus.stardustflashlink.core.LinkMetrics]
 * 靠这个格式反解在线率/掉线次数，格式一歪指标就全空。
 */
class LogStore(context: Context) {

    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, DIR_NAME)

    /** 服务循环与界面可能各自 new 一个实例读写同一批文件，所以锁放在 companion 里共用。 */

    fun append(level: String, text: String) {
        val bytes = (formatLine(level, text) + "\n").toByteArray(Charsets.UTF_8)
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

    /** 老→新的最后 [limit] 行；limit <= 0 返回空。 */
    fun recent(limit: Int = 500): List<String> {
        if (limit <= 0) return emptyList()
        // 进锁读：避免读到 append 写了一半的尾部。
        return synchronized(LOCK) { readLines(baseFile).takeLast(limit) }
    }

    /** sfl.log.3 → .2 → .1 → sfl.log，老→新（指标推导要按时间顺序看）。 */
    fun allLines(): List<String> {
        val lines = ArrayList<String>()
        synchronized(LOCK) {
            for (i in MAX_BACKUPS downTo 1) lines += readLines(archive(i))
            lines += readLines(baseFile)
        }
        return lines
    }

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

    private fun formatLine(level: String, text: String): String = try {
        LogEvents.format(System.currentTimeMillis(), level, text)
    } catch (_: Throwable) {
        // 格式器是纯函数，理论上不会抛；真出错也不能因为日志把调用点带崩。
        "[" + level + "] " + text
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
