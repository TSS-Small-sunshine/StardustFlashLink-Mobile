package top.tssplus.stardustflashlink.core

/**
 * 连接质量统计：全部从日志行推导，不养第二份状态文件。
 *
 * 好处：服务重启不清零、升级不丢数据、用户删了日志就从零开始算（PC metrics.py 同设计）。
 * 单测只喂字符串，不碰磁盘、不碰时间。
 *
 * 周期划分：`开始检查` 开启一个周期，之后的第一个判定行结束它：
 *  - `已在线，无需登录` → online
 *  - `登录成功` → relogin（并记录「开始检查 → 登录成功」的耗时）
 *  - `登录失败：…` / `登录结果：失败…` / `网络不可达，Ns 后重试` → fail
 *  - `跳过检查（…）` → skip（守卫跳过不算有效周期，不进在线率分母）
 */
object LinkMetrics {

    data class Summary(
        val checks: Int = 0,
        val online: Int = 0,
        val relogin: Int = 0,
        val fail: Int = 0,
        val skip: Int = 0,
        val uptimePct: Double? = null,
        val avgRecoverMs: Long? = null,
        val lastReloginAtMillis: Long? = null,
    )

    const val DEFAULT_DAYS = 7
    private const val MIN_DAYS = 1
    private const val MAX_DAYS = 30
    private const val DAY_MS = 24L * 60 * 60 * 1000

    private const val CYCLE_START = "开始检查"
    private const val EV_ONLINE = "已在线，无需登录"
    private const val EV_LOGIN_OK = "登录成功"
    private const val EV_LOGIN_FAIL = "登录失败"
    private const val EV_LOGIN_RESULT_FAIL = "登录结果：失败"
    private const val EV_LOGIN_RESULT_FAIL_ASCII = "登录结果:失败"
    private const val EV_SKIP = "跳过检查"
    private const val EV_UNREACHABLE = "网络不可达"

    /**
     * @param nowMillis 统计基准时刻（一般传 System.currentTimeMillis()）。
     * @param days 统计窗口天数，非法值（<1 / >30）回退 [DEFAULT_DAYS]，不会抛。
     */
    fun summarize(lines: List<String>, nowMillis: Long, days: Int = DEFAULT_DAYS): Summary {
        val spanDays = if (days in MIN_DAYS..MAX_DAYS) days else DEFAULT_DAYS
        val since = nowMillis - spanDays * DAY_MS

        var checks = 0
        var online = 0
        var relogin = 0
        var fail = 0
        var skip = 0
        var startAt: Long? = null
        var recoverSum = 0L
        var recoverCount = 0
        var lastRelogin: Long? = null

        for (line in lines) {
            val event = LogEvents.parse(line) ?: continue
            if (event.atMillis < since || event.atMillis > nowMillis) continue
            val text = event.text

            if (text.startsWith(CYCLE_START)) {
                checks++
                startAt = event.atMillis
                continue
            }
            // 窗口截断/日志被外部改过时可能只有判定行没有起点：无从配对，直接忽略。
            val cycleStart = startAt ?: continue
            when {
                text.startsWith(EV_ONLINE) -> {
                    online++
                    startAt = null
                }

                text.startsWith(EV_LOGIN_OK) -> {
                    relogin++
                    recoverSum += (event.atMillis - cycleStart).coerceAtLeast(0L)
                    recoverCount++
                    if (lastRelogin == null || event.atMillis > lastRelogin) lastRelogin = event.atMillis
                    startAt = null
                }

                text.startsWith(EV_LOGIN_FAIL) ||
                    text.startsWith(EV_LOGIN_RESULT_FAIL) ||
                    text.startsWith(EV_LOGIN_RESULT_FAIL_ASCII) ||
                    text.startsWith(EV_UNREACHABLE) -> {
                    fail++
                    startAt = null
                }

                text.startsWith(EV_SKIP) -> {
                    skip++
                    startAt = null
                }
            }
        }

        // 守卫跳过的周期不算「有效周期」，否则在家/移动网巡检会把在线率拖垮。
        val effective = checks - skip
        val uptime = if (effective > 0) round1((online + relogin) * 100.0 / effective) else null
        val avgRecover = if (recoverCount > 0) recoverSum / recoverCount else null
        return Summary(
            checks = checks,
            online = online,
            relogin = relogin,
            fail = fail,
            skip = skip,
            uptimePct = uptime,
            avgRecoverMs = avgRecover,
            lastReloginAtMillis = lastRelogin,
        )
    }

    /** 界面只显示 1 位小数；在这里收敛，避免各端格式化不一致。 */
    private fun round1(value: Double): Double = kotlin.math.round(value * 10.0) / 10.0
}

