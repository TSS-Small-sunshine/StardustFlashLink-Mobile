package top.tssplus.stardustflashlink.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Doze / 夜间冻结的兜底唤醒。
 *
 * 为什么需要：HyperOS 的夜间 deep-idle 连白名单进程也会冻结（见 docs/保活-HyperOS.md），
 * 冻结期间心跳是断的，NetworkCallback 也不会回调。用 `setAndAllowWhileIdle` 闹钟每 15 分钟
 * 把服务叫醒一次——它不保证准时，但 Doze 里仍会放行一次。
 *
 * 故意用 inexact 的 setAndAllowWhileIdle 而不是精确闹钟：精确闹钟要 SCHEDULE_EXACT_ALARM
 * 特殊权限，对这个场景（兜底重试）不值得让用户多开一个开关。
 */
internal object KeepAliveAlarm {

    private const val REQUEST_CODE = 12
    private const val INTERVAL_MS = 15 * 60 * 1000L

    /** 排下一次唤醒；服务每次醒来都会重排，形成自我续期。 */
    fun schedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingIntent(context) ?: return
        try {
            manager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + INTERVAL_MS,
                pending,
            )
        } catch (_: Throwable) {
            // 个别 ROM 禁止后台闹钟：退化成只有 NetworkCallback / 前台服务，不影响主流程。
        }
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingIntent(context) ?: return
        try {
            manager.cancel(pending)
            pending.cancel()
        } catch (_: Throwable) {
            // 忽略：取消失败最坏只是多醒一次。
        }
    }

    private fun pendingIntent(context: Context): PendingIntent? = try {
        PendingIntent.getService(
            context,
            REQUEST_CODE,
            Intent(context, KeepAliveService::class.java).setAction(KeepAliveService.ACTION_RETRY_NOW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    } catch (_: Throwable) {
        null
    }
}