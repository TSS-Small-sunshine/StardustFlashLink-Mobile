package top.tssplus.stardustflashlink.core

/**
 * 指数退避。移动端网络变化快，所以步长比 PC 版（5→60 分钟）短得多：
 * 5s → 10s → 30s → 60s → 300s 封顶。
 */
class Backoff(private val stepsSeconds: IntArray = DEFAULT_STEPS) {

    private var index = 0

    /** 已经连续失败过的次数（成功时清零）。 */
    val attempts: Int
        get() = index

    /** 下一次应该等待的秒数（不推进状态）。 */
    val currentDelaySeconds: Int
        get() = stepsSeconds[index.coerceAtMost(stepsSeconds.lastIndex)]

    /** 取当前延迟并推进到下一档。 */
    fun nextDelaySeconds(): Int {
        val delay = currentDelaySeconds
        if (index < stepsSeconds.lastIndex) index++
        return delay
    }

    fun reset() {
        index = 0
    }

    companion object {
        val DEFAULT_STEPS = intArrayOf(5, 10, 30, 60, 300)
    }
}
