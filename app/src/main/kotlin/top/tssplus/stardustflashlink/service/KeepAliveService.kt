package top.tssplus.stardustflashlink.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.content.ContextCompat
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
import top.tssplus.stardustflashlink.core.GuardConfig
import top.tssplus.stardustflashlink.core.LinkDecision
import top.tssplus.stardustflashlink.core.LinkPhase
import top.tssplus.stardustflashlink.core.LinkPolicy
import top.tssplus.stardustflashlink.core.LinkSnapshot
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.core.NetworkGuard
import top.tssplus.stardustflashlink.data.AppLog
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.data.ProfileStore
import top.tssplus.stardustflashlink.net.DrcomAndroid
import top.tssplus.stardustflashlink.net.NetworkEvent
import top.tssplus.stardustflashlink.net.NetworkMonitor
import top.tssplus.stardustflashlink.runtime.LinkRuntime
import top.tssplus.stardustflashlink.ui.MainActivity

/**
 * 常驻前台服务：保持在线 + 掉线重登。
 *
 * 循环：自动方案切换 → 网络位置守卫 → 探测 → 发现参数 → 登录 → 退避，决策交给 :core 的 [LinkPolicy]。
 *
 * 四条容易被忽略的规则（分别来自 PC 版踩坑与 HyperOS 保活）：
 *  1. 每轮先 probe，不假设上一轮状态连续（会被系统冻结）；
 *  2. probe 的 reachable=false 只当「网络没通」，按退避重试，绝不判成密码错；
 *  3. 守卫与自动方案切换放在最前面：不在校园网就别发认证请求，省电也更安全；
 *  4. 换网 / 重连必须立刻重试，不等退避到点（NetworkMonitor → [wake]）。
 */
class KeepAliveService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null

    private lateinit var prefs: Prefs
    private lateinit var client: DrcomAndroid
    private lateinit var monitor: NetworkMonitor
    private lateinit var profileStore: ProfileStore
    private val policy = LinkPolicy()

    /** 唤醒信号：网络变化或用户点「立即登录」，让等待中的循环马上醒来。 */
    private val wake = Channel<WakeReason>(Channel.CONFLATED)

    private var snapshot = LinkSnapshot()

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        client = DrcomAndroid(this)
        monitor = NetworkMonitor(this)
        profileStore = ProfileStore(this)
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
                AppLog.log("SERVICE", "收到「立即重试」")
                KeepAliveAlarm.schedule(this)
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
        AppLog.log("SERVICE", "常驻服务已停止")
        super.onDestroy()
    }

    private fun startLoop() {
        monitor.start(::onNetworkChanged)
        loopJob = scope.launch { runLoop() }
    }

    private fun onNetworkChanged(event: NetworkEvent) {
        AppLog.log("SERVICE", 
            "网络变化：" + (if (event.connected) "已连接" else "已断开") +
                (if (event.wifi) "（Wi-Fi " + event.ssid.ifEmpty { "未知" } + "）" else ""),
        )
        updateSnapshot { it.copy(ssid = event.ssid) }
        // 断开也唤醒一次：让循环尽快把「在线」改成「网络不可达」，而不是继续显示在线。
        if (event.connected) policy.reset()
        wake.trySend(WakeReason.NetworkChanged)
    }

    private suspend fun runLoop() {
        AppLog.log("SERVICE", "常驻服务已启动")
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
                    AppLog.warn("SERVICE", "跳过检查（未配置账号）")
                    waitFor(WAIT_UNCONFIGURED_SECONDS)
                    continue
                }

                // 没有 Wi-Fi 就别发请求：开着移动数据时这些请求会走蜂窝，网关不可达还白烧流量。
                if (!client.hasWifi()) {
                    AppLog.warn("SERVICE", "跳过检查（未连接 Wi-Fi，避免走移动数据）")
                    updateSnapshot {
                        it.copy(
                            phase = LinkPhase.IDLE,
                            detail = "未连接 Wi-Fi，已暂停",
                            gateway = prefs.gateway,
                            ssid = "",
                        )
                    }
                    waitFor(intervalSeconds())
                    continue
                }

                val gateway = prefs.gateway.ifBlank { Prefs.DEFAULT_GATEWAY }
                val ssid = monitor.currentSsid()
                val localIps = monitor.currentLocalIps()
                // 每轮先把「环境」写清楚：出问题时这行就能区分「没连对 Wi-Fi / 没权限读 SSID / 守卫拦了」。
                AppLog.log(
                    "SERVICE",
                    "环境：Wi-Fi=" + ssid.ifBlank { "<无权限读名称>" } +
                        " ip=" + localIps.joinToString(",").ifBlank { "-" } +
                        " SSID权限=" + ssidPermissionState() +
                        " 守卫=" + (if (prefs.guardEnabled) "开" else "关"),
                )

                // 1) 自动方案切换必须在守卫判定之前：方案会改掉守卫白名单，先切再判。
                val switched = runCatching { profileStore.maybeAutoSwitch(ssid) }.getOrDefault("")
                if (switched.isNotEmpty()) {
                    AppLog.log("SERVICE", "已按当前 Wi-Fi（" + ssid + "）自动切换到配置方案「" + switched + "」")
                }

                // 2) 网络位置守卫：不在校园网就跳过本轮（不算失败，不动退避）。
                val guard = runCatching { prefs.guardConfig() }.getOrNull() ?: GuardConfig()
                val decision = NetworkGuard.decide(guard, ssid, localIps)
                updateSnapshot { it.copy(ssid = ssid) }
                if (guard.enabled) {
                    AppLog.log(
                        "SERVICE",
                        "网络位置守卫：" + (if (decision.allowed) "放行" else "拦截（" + decision.reason + "）"),
                    )
                }
                if (!decision.allowed) {
                    AppLog.log("SERVICE", "跳过检查（不在校园网）：" + decision.reason)
                    updateSnapshot {
                        it.copy(
                            phase = LinkPhase.IDLE,
                            detail = decision.reason.ifBlank { "不在校园网，已跳过" },
                            gateway = gateway,
                            ssid = ssid,
                        )
                    }
                    waitFor(intervalSeconds())
                    continue
                }

                updateSnapshot {
                    it.copy(
                        phase = LinkPhase.DISCOVERING,
                        detail = "正在检查在线状态",
                        gateway = gateway,
                        ssid = ssid,
                    )
                }
                AppLog.log("SERVICE", "开始检查 (reason=periodic)")

                // 只在「真的在发请求」时持锁，退避等待和巡检期间不占 WakeLock。
                val probeDecision = withWakeLock { policy.onProbe(client.probe(gateway)) }
                updateSnapshot { it.copy(lastCheckAtMillis = System.currentTimeMillis()) }
                when (probeDecision) {
                    LinkDecision.OnlineNow -> {
                        AppLog.log("SERVICE", "已在线，无需登录")
                        stayOnline(gateway)
                    }
                    LinkDecision.ReloginNow -> {
                        AppLog.log("SERVICE", "探测到离线，准备重登")
                        loginAndSettle(gateway, rediscovered = false)
                    }
                    is LinkDecision.Wait -> waitThenRetry("网络不可达", probeDecision.seconds)
                    is LinkDecision.Halt -> halt(probeDecision.reason)
                    LinkDecision.RediscoverNow -> loginAndSettle(gateway, rediscovered = false)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                AppLog.error("SERVICE", "循环异常：" + (t.message ?: t.javaClass.simpleName))
                waitThenRetry("内部异常", INTERNAL_ERROR_WAIT_SECONDS)
            }
        }
    }

    /** 已经在线：刷新快照并按配置的间隔等下一次巡检。 */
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
        val interval = intervalSeconds()
        AppLog.log("SERVICE", "在线确认，" + (interval / 60) + " 分钟后复查")
        waitFor(interval)
    }

    /** 发现参数 → 登录。rediscovered=true 表示本轮已经重发现过一次。 */
    private suspend fun loginAndSettle(gateway: String, rediscovered: Boolean) {
        updateSnapshot { it.copy(phase = LinkPhase.DISCOVERING, detail = "正在发现网关参数") }
        val params = withWakeLock { client.discover() }
        if (!params.isLoginReady) {
            AppLog.warn("SERVICE", "参数发现失败（缺 ip/mac/ac，可能没连校园 Wi-Fi）")
            val failed = policy.onDiscoverFailed()
            when (failed) {
                is LinkDecision.Wait -> waitThenRetry("参数发现失败", failed.seconds)
                is LinkDecision.Halt -> halt(failed.reason)
                else -> waitThenRetry("参数发现失败", MIN_WAIT_SECONDS)
            }
            return
        }

        updateSnapshot { it.copy(userIp = params.userIp, acName = params.acName, ssid = monitor.currentSsid()) }
        AppLog.log("SERVICE", "参数就绪 ip=" + params.userIp + " ac=" + params.acName)
        updateSnapshot { it.copy(phase = LinkPhase.LOGGING_IN, detail = "正在登录…") }

        val outcome = withWakeLock {
            client.login(
                gateway = gateway,
                params = params,
                account = prefs.account,
                password = prefs.password,
                terminalType = prefs.terminalType,
                suffix = prefs.suffix,
            )
        }

        when (val decided = policy.onLoginOutcome(outcome, rediscovered)) {
            LinkDecision.OnlineNow -> {
                AppLog.log("SERVICE", "登录成功")
                stayOnline(gateway)
            }
            LinkDecision.RediscoverNow -> {
                AppLog.log("SERVICE", "AC 认证失败，重新发现参数后再试一次")
                loginAndSettle(gateway, rediscovered = true)
            }
            is LinkDecision.Wait -> {
                AppLog.error("SERVICE", "登录失败：" + outcomeText(outcome))
                waitThenRetry(outcomeText(outcome), decided.seconds)
            }
            is LinkDecision.Halt -> {
                AppLog.error("SERVICE", "登录失败：" + decided.reason)
                halt(decided.reason)
            }
            LinkDecision.ReloginNow -> loginAndSettle(gateway, rediscovered = rediscovered)
        }
    }

    /** 退避等待；期间网络变化或「立即重试」会提前唤醒。 */
    private suspend fun waitThenRetry(reason: String, seconds: Int) {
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
        AppLog.warn("SERVICE", reason + "，" + waitSeconds + " 秒后重试")
        val woken = waitFor(waitSeconds)
        if (woken != null) AppLog.log("SERVICE", "提前唤醒：" + woken.name)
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
        AppLog.error("SERVICE", "停止自动重试：" + reason)
        val woken = wake.receive()
        policy.reset()
        AppLog.log("SERVICE", "恢复重试：" + woken.name)
    }

    /** 等 seconds 秒；返回 null 表示正常到点，非 null 表示被提前唤醒。 */
    private suspend fun waitFor(seconds: Int): WakeReason? =
        withTimeoutOrNull(seconds.coerceAtLeast(1) * 1000L) { wake.receive() }

    /** 巡检间隔由用户配置（分钟，1..1440）。 */
    private fun intervalSeconds(): Int = prefs.intervalMinutes.coerceIn(1, 1440) * 60

    /** SSID 读取权限状态：没有它，方案自动切换与位置守卫都拿不到 Wi-Fi 名。 */
    private fun ssidPermissionState(): String {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            "已授权"
        } else {
            "未授权"
        }
    }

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