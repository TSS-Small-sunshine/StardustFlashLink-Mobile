package top.tssplus.stardustflashlink.runtime

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import top.tssplus.stardustflashlink.core.LinkSnapshot

/** 一条操作日志。 */
data class LogLine(val atMillis: Long, val text: String)

/**
 * 进程内共享状态：前台服务写，Compose 读。
 *
 * 故意做成单例：服务和 Activity 同进程，省掉 Binder / AIDL 的一整套样板，
 * 也让「日志页」能实时看到状态机在干什么。服务被杀后这里自然是空的，
 * 此时 running=false，UI 会提示重新开启。
 */
object LinkRuntime {

    private const val MAX_LOG_LINES = 500

    private val _snapshot = MutableStateFlow(LinkSnapshot())
    val snapshot: StateFlow<LinkSnapshot> = _snapshot.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _logs = MutableStateFlow<List<LogLine>>(emptyList())
    val logs: StateFlow<List<LogLine>> = _logs.asStateFlow()

    fun publish(value: LinkSnapshot) {
        _snapshot.value = value
    }

    fun update(block: (LinkSnapshot) -> LinkSnapshot) {
        _snapshot.update(block)
    }

    fun setRunning(value: Boolean) {
        _running.value = value
    }

    fun log(text: String) {
        val line = LogLine(System.currentTimeMillis(), text)
        _logs.update { (it + line).takeLast(MAX_LOG_LINES) }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}