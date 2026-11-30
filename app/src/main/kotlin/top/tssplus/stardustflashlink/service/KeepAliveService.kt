package top.tssplus.stardustflashlink.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.core.LinkDecision
import top.tssplus.stardustflashlink.core.LinkPhase
import top.tssplus.stardustflashlink.core.LinkPolicy
import top.tssplus.stardustflashlink.core.LinkSnapshot
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.core.LoginRequest
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.net.DrcomAndroid
import top.tssplus.stardustflashlink.net.NetworkEvent
import top.tssplus.stardustflashlink.net.NetworkMonitor
import top.tssplus.stardustflashlink.runtime.LinkRuntime
import top.tssplus.stardustflashlink.ui.MainActivity

/**
 * 常驻前台服务：保持在线 + 掉线重登。
 *
 * 循环就是 docs/认证协议.md 里那张表：探测 → 发现参数 → 登录 → 退避，
 * 决策全部交给 :core 的 [LinkPolicy]（纯逻辑、有单测），这里只负责执行与通知。
 *
 * 三个容易被忽略的点（都来自保活文档）：
 *  1. 被 HyperOS 冻结后醒来心跳是断的，所以每轮先 probe，不假设状态连续；
 *  2. probe 的 reachable=false 不能当「密码错」，只当网络没通，退避重试；
 *  3. 换网 / 重连必须立刻重试，不等退避到点（NetworkMonitor → [wake]）。
 */
class KeepAliveService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null

    private lateinit var prefs: Prefs
    private lateinit var client: DrcomAndroid
    private lateinit var monitor: NetworkMonitor
    private val policy = LinkPolicy()

    /** 唤醒信号：网络变化或用户点「立即登录」，让等待中的循环马上醒来。 */
    private val wake = Channel<WakeReason>(Channel.CONFLATED)

    private var snapshot = LinkSnapshot()

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        client = DrcomAndroid(this)
        monitor = NetworkMonitor(this)
        createChannel()
        snapshot = LinkSnapshot(phase = LinkPhase.IDLE, detail = "启动中", gateway = prefs.gateway)
        startForegroundCompat(buildNotification(snapshot))
        LinkRuntime.setRunning(true)
        LinkRuntime.publish(snapshot)
        // Doze / 夜间冻结的兜底：闹钟每 15 分钟叫醒一次，醒来后自我续期。
        KeepAliveAlarm.schedule(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RETRY_NOW -> {
                policy.reset()
                KeepAliveAlarm.schedule(this)
                LinkRuntime.log("收到「立即重试」")
                wake.trySend(WakeReason.RetryNow)
            }
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        if (loopJob?.isActive != true) startLoop()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        loopJob?.cancel()
        scope.cancel()
        if (::monitor.isInitialized) monitor.stop()
        KeepAliveAlarm.cancel(this)
        LinkRuntime.setRunning(false)
        LinkRuntime.log("常驻服务已停止")
        super.onDestroy()
    }

    private fun startLoop() {
        monitor.start(::onNetworkChanged)
        loopJob = scope.launch { runLoop() }
    }

    private fun onNetworkChanged(event: NetworkEvent) {
        LinkRuntime.log(
            "网络变化：" + (if (event.connected) "已连接" else "已断开") +
                (if (event.wifi) "（Wi-Fi" + event.ssid.let { if (it.isEmpty()) "" else " " + it } + "）" else ""),
        )
        updateSnapshot { it.copy(ssid = event.ssid) }
        // 断开也唤醒一次：让循环尽快把在线状态改成「网络不可达」，而不是继续显示在线。
        if (event.connected) policy.reset()
        wake.trySend(WakeReason.NetworkChanged)
    }

    private suspend fun runLoop() {
        LinkRuntime.log("常驻服务已启动")
        while (currentCoroutineContext().isActive) {
            try {
                if (!prefs.isConfigured) {
                    updateSnapshot {
                        LinkSnapshot(
                            phase = LinkPhase.IDLE,
                            detail = "还没填账号密码",
                            gateway = prefs.gateway,
                        )
                    }
                    LinkRuntime.log("等待配置：账号或密码为空")
                    waitFor(WAIT_UNCONFIGURED_SECONDS)
                    continue
                }

                val gateway = prefs.gateway.ifBlank { Prefs.DEFAULT_GATEWAY }
                updateSnapshot {
                    it.copy(
                        phase = LinkPhase.DISCOVERING,
                        detail = "正在检查在线状态",
                        gateway = gateway,
                        ssid = monitor.currentSsid(),
                    )
                }

                // 只在「真的在发请求」时持锁，退避等待和 5 分钟巡检期间不占 WakeLock。
                val decision = withWakeLock { policy.onProbe(client.probe(gateway)) }
                updateSnapshot { it.copy(lastCheckAtMillis = System.currentTimeMillis()) }
                when (decision) {
                    LinkDecision.OnlineNow -> stayOnline(gateway)
                    LinkDecision.ReloginNow -> {
                        LinkRuntime.log("探测到离线，准备重登")
                        loginAndSettle(gateway, rediscovered = false)
                    }
                    is LinkDecision.Wait -> waitThenRetry(decision.seconds, "网络不可达")
                    is LinkDecision.Halt -> halt(decision.reason)
                    LinkDecision.RediscoverNow -> loginAndSettle(gateway, rediscovered = false)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                LinkRuntime.log("循环异常：" + (t.message ?: t.javaClass.simpleName))
                waitThenRetry(INTERNAL_ERROR_WAIT_SECONDS, "内部异常")
            }
        }
    }

    /** 已经在线：只刷新快照并等下一次巡检。 */
    private suspend fun stayOnline(gateway: String) {
        val now = System.currentTimeMillis()
        updateSnapshot {
            it.copy(
                phase = LinkPhase.ONLINE,
                detail = "已在线，正在保持",
                onlineSinceMillis = if (it.phase == LinkPhase.ONLINE && it.onlineSinceMillis > 0L) it.onlineSinceMillis else now,
                lastCheckAtMillis = now,
                attempts = 0,
                nextRetryAtMillis = 0L,
                gateway = gateway,
                ssid = monitor.currentSsid(),
            )
        }
        LinkRuntime.log("在线确认，" + LinkPolicy.PROBE_INTERVAL_SECONDS + " 秒后复查")
        waitFor(LinkPolicy.PROBE_INTERVAL_SECONDS)
    }

    /** 发现参数 → 登录。rediscovered=true 表示本轮已经重发现过一次。 */
    private suspend fun loginAndSettle(gateway: String, rediscovered: Boolean) {
        updateSnapshot { it.copy(phase = LinkPhase.DISCOVERING, detail = "正在发现网关参数") }
        val params = withWakeLock { client.discover() }
        if (!params.isLoginReady) {
            LinkRuntime.log("参数不完整（缺 ip/mac/ac），可能没连校园 Wi-Fi")
            val decision = policy.onDiscoverFailed()
            when (decision) {
                is LinkDecision.Wait -> waitThenRetry(decision.seconds, "参数发现失败")
                is LinkDecision.Halt -> halt(decision.reason)
                else -> waitThenRetry(MIN_WAIT_SECONDS, "参数发现失败")
            }
            return
        }

        updateSnapshot { it.copy(userIp = params.userIp, acName = params.acName, ssid = monitor.currentSsid()) }
        LinkRuntime.log("参数就绪 ip=" + params.userIp + " ac=" + params.acName)
        updateSnapshot { it.copy(phase = LinkPhase.LOGGING_IN, detail = "正在登录…") }

        val outcome = withWakeLock {
            client.login(
                gateway = gateway,
                params = params,
                account = prefs.account,
                password = prefs.password,
                terminalType = prefs.terminalType,
            )
        }
        LinkRuntime.log("登录结果：" + outcomeText(outcome))

        when (val decision = policy.onLoginOutcome(outcome, rediscovered)) {
            LinkDecision.OnlineNow -> stayOnline(gateway)
            LinkDecision.RediscoverNow -> {
                LinkRuntime.log("AC 认证失败，重新发现参数后再试一次")
                loginAndSettle(gateway, rediscovered = true)
            }
            is LinkDecision.Wait -> waitThenRetry(decision.seconds, outcomeText(outcome))
            is LinkDecision.Halt -> halt(decision.reason)
            LinkDecision.ReloginNow -> loginAndSettle(gateway, rediscovered = rediscovered)
        }
    }

    /** 退避等待；期间网络变化或「立即重试」会提前唤醒。 */
    private suspend fun waitThenRetry(seconds: Int, reason: String) {
        val waitSeconds = seconds.coerceAtLeast(MIN_WAIT_SECONDS)
        val nextAt = System.currentTimeMillis() + waitSeconds * 1000L
        updateSnapshot {
            it.copy(
                phase = LinkPhase.RETRYING,
                detail = reason + "，" + waitSeconds + " 秒后重试",
                attempts = policy.attempts,
                nextRetryAtMillis = nextAt,
                lastCheckAtMillis = System.currentTimeMillis(),
            )
        }
        LinkRuntime.log(reason + " → " + waitSeconds + " 秒后重试")
        val woken = waitFor(waitSeconds)
        if (woken != null) LinkRuntime.log("提前唤醒：" + woken.name)
        updateSnapshot { it.copy(nextRetryAtMillis = 0L) }
    }

    /** 停止自动重试，等用户处理（改配置 / 点立即登录 / 换网）。 */
    private suspend fun halt(reason: String) {
        updateSnapshot {
            it.copy(
                phase = LinkPhase.ERROR,
                detail = reason,
                attempts = policy.attempts,
                nextRetryAtMillis = 0L,
            )
        }
        LinkRuntime.log("停止自动重试：" + reason)
        val woken = wake.receive()
        policy.reset()
        LinkRuntime.log("恢复重试：" + woken.name)
    }

    /** 等 seconds 秒；返回 null 表示正常到点，非 null 表示被提前唤醒。 */
    private suspend fun waitFor(seconds: Int): WakeReason? =
        withTimeoutOrNull(seconds.coerceAtLeast(1) * 1000L) { wake.receive() }

    private suspend fun <T> withWakeLock(block: suspend () -> T): T {
        val power = getSystemService(PowerManager::class.java)
        var lock: PowerManager.WakeLock? = null
        try {
            lock = power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
            lock?.acquire(WAKE_LOCK_TIMEOUT_MS)
            return block()
        } finally {
            try {
                if (lock?.isHeld == true) lock.release()
            } catch (_: Throwable) {
                // 释放失败不影响主流程
            }
        }
    }

    private fun updateSnapshot(block: (LinkSnapshot) -> LinkSnapshot) {
        snapshot = block(snapshot)
        LinkRuntime.publish(snapshot)
        notifyStatus(snapshot)
    }

    private fun notifyStatus(value: LinkSnapshot) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        try {
            manager.notify(NOTIFICATION_ID, buildNotification(value))
        } catch (_: Throwable) {
            // 通知被禁用时不要拖垮状态机
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(value: LinkSnapshot): Notification {
        val open = PendingIntent.getActivity(
            this,
            REQUEST_OPEN,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val retry = PendingIntent.getService(
            this,
            REQUEST_RETRY,
            Intent(this, KeepAliveService::class.java).setAction(ACTION_RETRY_NOW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val detail = value.detail.ifBlank { getString(R.string.notif_text) }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.action_login), retry)
            .build()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun outcomeText(outcome: LoginOutcome): String = when (outcome) {
        LoginOutcome.Success -> "认证成功"
        LoginOutcome.AlreadyOnline -> "已经在线"
        LoginOutcome.AcAuthFailed -> "AC 认证失败"
        LoginOutcome.BadCredentials -> "账号或密码错误"
        LoginOutcome.PcTerminalLimit -> "被识别成 PC 终端"
        is LoginOutcome.Failed -> "失败：" + outcome.message
    }

    /** 被谁唤醒的，只用于日志。 */
    private enum class WakeReason { RetryNow, NetworkChanged }

    companion object {
        private const val CHANNEL_ID = "keep_alive"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_OPEN = 10
        private const val REQUEST_RETRY = 11
        private const val WAKE_LOCK_TAG = "StardustFlashLink:keepalive"
        private const val WAKE_LOCK_TIMEOUT_MS = 60_000L
        private const val WAIT_UNCONFIGURED_SECONDS = 10
        private const val MIN_WAIT_SECONDS = 5
        private const val INTERNAL_ERROR_WAIT_SECONDS = 30

        private const val ACTION_START = "top.tssplus.stardustflashlink.action.START"
        private const val ACTION_STOP = "top.tssplus.stardustflashlink.action.STOP"
        internal const val ACTION_RETRY_NOW = "top.tssplus.stardustflashlink.action.RETRY_NOW"

        fun start(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, KeepAliveService::class.java))
        }

        /**
         * 配置齐全且用户开了「常驻保持在线」时，确保服务在跑。
         * App 进程被系统清掉后服务不会自己回来，所以在 Activity 启动 / 保存配置后兜一手。
         */
        fun ensureRunning(context: Context) {
            val prefs = Prefs(context)
            if (!prefs.keepAliveEnabled || !prefs.isConfigured) return
            if (LinkRuntime.running.value) return
            start(context)
        }

        /** 放弃当前等待，立刻重试（也会顺带清掉 Halt 状态）。 */
        fun retryNow(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java).setAction(ACTION_RETRY_NOW)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}