package top.tssplus.stardustflashlink.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.data.AppLog

/**
 * 开机 / 覆盖安装后拉起常驻服务。
 *
 * 三重条件缺一不可：用户开了「常驻保持在线」、开了「开机自启」、账号密码齐全。
 * OEM 的 FGS 后台上限可能直接拒绝启动，所以整体 try/catch，绝不让开机广播崩掉。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val prefs = Prefs(context)
        if (!prefs.keepAliveEnabled || !prefs.autoStartOnBoot || !prefs.isConfigured) return

        try {
            KeepAliveService.start(context)
            AppLog.log("SERVICE", "开机自启：已拉起常驻服务")
        } catch (t: Throwable) {
            AppLog.warn("SERVICE", "开机自启失败：" + (t.message ?: t.javaClass.simpleName))
        }
    }
}