package top.tssplus.stardustflashlink.core.net

/** 一次 HTTP 请求。只用 JDK 标准库能表达的字段，不引第三方客户端。 */
data class HttpRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    /** 发现参数时必须为 false：要读 302 的 Location，不能让底层跟过去。 */
    val followRedirects: Boolean = true,
    val timeoutMs: Int = 8_000,
)

data class HttpResponse(
    val code: Int,
    val location: String?,
    val body: String,
)

/** 网络层失败（DNS / 连不上 / 超时 / 读中断）。与「服务器返回了错误码」严格区分。 */
class TransportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 可注入的 HTTP 层：生产用 JdkHttpTransport，单测塞假的，不需要真机。 */
fun interface HttpTransport {
    fun execute(request: HttpRequest): HttpResponse
}

/**
 * 在线探测三态。
 * reachable=false 表示请求根本没到网关（没连 Wi-Fi / 被冻结 / 断网），
 * 这种情况既不能判「在线」，也不能判「密码错」。
 */
data class ProbeResult(
    val reachable: Boolean,
    val online: Boolean,
)