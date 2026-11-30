package top.tssplus.stardustflashlink

import android.app.Application
import android.os.Build
import top.tssplus.stardustflashlink.data.AppLog
import top.tssplus.stardustflashlink.data.CrashLog

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        // 进程一起来就初始化日志：开机自启先醒的是前台服务，不能等 Activity 才落盘。
        AppLog.init(this)
        // 崩溃捕获要尽早装：Application.onCreate 之前就崩的极少，但从这里开始都有证据。
        CrashLog.install(this)
        AppLog.log("APP", "进程启动 v" + versionName() + "（API " + Build.VERSION.SDK_INT + " / " +
            Build.MANUFACTURER + " " + Build.MODEL + "）")
        // 上次是非正常退出（崩溃）就当场说清楚，别让用户以为「自己掉线了」。
        val crash = CrashLog.lastCrashSummary(this)
        if (crash != null) {
            AppLog.warn("APP", "上次运行崩溃过：" + crash)
        }
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Throwable) {
        "?"
    }
}