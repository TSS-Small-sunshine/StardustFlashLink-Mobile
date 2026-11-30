package top.tssplus.stardustflashlink.data

import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build

/**
 * 设备与版本信息：诊断包的 device.txt 和「关于」页共用。
 *
 * 用 PackageManager 而不是 BuildConfig：app 没开 buildConfig 生成开关。
 */
object DeviceInfo {

    fun summary(context: Context): String {
        val lines = mutableListOf<String>()
        lines += "厂商：" + Build.MANUFACTURER
        lines += "型号：" + Build.MODEL
        lines += "设备代号：" + Build.DEVICE
        lines += "Android：" + Build.VERSION.RELEASE + "（API " + Build.VERSION.SDK_INT + "）"
        lines += "App 版本：" + versionName(context) + "（" + versionCode(context) + "）"
        lines += "ABI：" + Build.SUPPORTED_ABIS.joinToString(", ")
        return lines.joinToString("\n") + "\n"
    }

    fun versionName(context: Context): String = packageInfo(context)?.versionName.orEmpty()

    @Suppress("DEPRECATION")
    fun versionCode(context: Context): Long {
        val info = packageInfo(context) ?: return 0L
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            // API 26..27 只有 int 版 versionCode（28 起废弃但保留）。
            info.versionCode.toLong()
        }
    }

    @Suppress("DEPRECATION")
    private fun packageInfo(context: Context): PackageInfo? = try {
        context.packageManager.getPackageInfo(context.packageName, 0)
    } catch (_: Throwable) {
        null
    }
}
