package top.tssplus.stardustflashlink

import android.app.Application
import top.tssplus.stardustflashlink.data.AppLog

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        // 进程一起来就初始化日志：开机自启先醒的是前台服务，不能等 Activity 才落盘。
        AppLog.init(this)
    }
}
