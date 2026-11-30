package top.tssplus.stardustflashlink.core.net

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection

/**
 * 唯一的生产实现：JDK 的 HttpURLConnection，不引 OkHttp。
 *
 * 三个细节都是真机踩出来的：
 *  1. 发现参数必须 followRedirects=false，跟过去就拿不到 Location 了；
 *  2. code >= 400 时 body 在 errorStream 里，不在 inputStream；
 *  3. 302 的输入流经常读不出来（连接已被网关提前关掉），body 读取失败绝不能
 *     把整个请求判失败——发现参数靠的是 302 的 Location，body 只是兜底。
 */
class JdkHttpTransport(
    /**
     * 可选：自定义连接的打开方式。Android 侧传 `Network.openConnection(url)`，把请求绑到当前 Wi-Fi。
     *
     * 为什么需要它（真机 bug）：手机同时开着移动数据时，默认网络可能是蜂窝，
     * 校园网关在 Wi-Fi 侧根本不可达，参数发现还可能拿到错误的重定向。
     * null = `URL.openConnection()`（纯 JVM / 单测保持原行为）。
     */
    private val openConnection: ((URL) -> URLConnection)? = null,
) : HttpTransport {

    override fun execute(request: HttpRequest): HttpResponse {
        val conn: HttpURLConnection = try {
            val url = URL(request.url)
            (openConnection?.invoke(url) ?: url.openConnection()) as HttpURLConnection
        } catch (e: Exception) {
            throw TransportException("无法创建连接：" + e.message, e)
        }

        try {
            conn.requestMethod = request.method
            for ((name, value) in request.headers) {
                conn.setRequestProperty(name, value)
            }
            conn.instanceFollowRedirects = request.followRedirects
            conn.connectTimeout = request.timeoutMs
            conn.readTimeout = request.timeoutMs

            // 先取状态码与 Location：发现参数完全依赖它们，body 读不出来也得带回去。
            val code = conn.responseCode
            val location = conn.getHeaderField("Location")

            val body = try {
                val stream = if (code >= 400) conn.errorStream else conn.inputStream
                stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            } catch (_: Exception) {
                ""
            }

            return HttpResponse(code = code, location = location, body = body)
        } catch (e: Exception) {
            throw TransportException("HTTP 请求失败：" + e.message, e)
        } finally {
            conn.disconnect()
        }
    }
}
