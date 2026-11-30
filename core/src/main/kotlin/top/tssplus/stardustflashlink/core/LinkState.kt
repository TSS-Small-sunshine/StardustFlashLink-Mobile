package top.tssplus.stardustflashlink.core

/**
 * 链路状态机的对外状态。UI 与通知只读 [LinkSnapshot]，不反向修改。
 *
 * 为什么要区分这么细：HyperOS 夜间会冻结进程，醒来后心跳是断的（见 docs/保活-HyperOS.md）。
 * 「没连上网」和「连上网但被踢下线」必须分开表达，否则会被误判成密码错误。
 */
enum class LinkPhase {
    /** 未启动，或还没配置账号。 */
    IDLE,

    /** 正在从强制门户的 302 重定向里发现登录参数。 */
    DISCOVERING,

    /** 参数就绪，正在提交登录。 */
    LOGGING_IN,

    /** 已确认在线，等待下一次巡检。 */
    ONLINE,

    /** 已确认离线，按退避等待重试。 */
    RETRYING,

    /** 需要用户处理（凭据错误 / 实现缺陷），自动重试已停止。 */
    ERROR,
}

/** 某一时刻的链路快照。不可变，可跨线程直接传递。 */
data class LinkSnapshot(
    val phase: LinkPhase = LinkPhase.IDLE,
    /** 给用户看的一句话，例如「离线，12 秒后重试」。 */
    val detail: String = "",
    /** 最近一次确认在线的时刻（epoch millis），0 表示本轮从未在线。 */
    val onlineSinceMillis: Long = 0L,
    /** 最近一次探测的时刻（epoch millis）。 */
    val lastCheckAtMillis: Long = 0L,
    /** 连续失败次数，成功时归零。 */
    val attempts: Int = 0,
    /** 下一次重试的到点时刻（epoch millis），0 表示没有排期。 */
    val nextRetryAtMillis: Long = 0L,
    val gateway: String = "",
    val userIp: String = "",
    val acName: String = "",
    /** 当前 Wi-Fi SSID，取不到时为空串。 */
    val ssid: String = "",
) {
    val isOnline: Boolean
        get() = phase == LinkPhase.ONLINE
}