package top.tssplus.stardustflashlink.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 传输层单测：用假的 [HttpURLConnection] 证明注入点真的生效，不联网。
 *
 * 重点防回归：Android 侧必须能把请求绑到 Wi-Fi 网络（`Network.openConnection`），
 * 否则开着移动数据时认证请求会走蜂窝，网关不可达。
 */
class JdkHttpTransportTest {

    /** 最小可用的 HttpURLConnection 替身：只实现 [JdkHttpTransport] 真正会碰的方法。 */
    private class FakeConnection(
        url: URL,
        private val code: Int = 200,
        private val location: String? = null,
        private val body: String = "",
        private val errorBody: String? = null,
    ) : HttpURLConnection(url) {
        var disconnectCount = 0
        var connectCount = 0

        override fun connect() {
            connectCount++
        }

        override fun disconnect() {
            disconnectCount++
        }

        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int = code

        override fun getHeaderField(name: String?): String? =
            if (name.equals("Location", ignoreCase = true)) location else null

        override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray())

        override fun getErrorStream(): InputStream? =
            errorBody?.let { ByteArrayInputStream(it.toByteArray()) }

        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()
    }

    @Test
    fun 自定义打开方式真的被用来建连接() {
        val fake = FakeConnection(
            url = URL("http://172.16.80.3/"),
            code = 302,
            location = "http://172.16.80.3/a79.htm?wlanuserip=10.1.2.3",
        )
        val opened = mutableListOf<URL>()
        val transport = JdkHttpTransport { url ->
            opened += url
            fake
        }

        val response = transport.execute(HttpRequest(url = "http://172.16.80.3/", followRedirects = false))

        assertEquals(1, opened.size)
        assertEquals("http://172.16.80.3/", opened[0].toString())
        assertEquals(302, response.code)
        assertEquals("http://172.16.80.3/a79.htm?wlanuserip=10.1.2.3", response.location)
        assertEquals(1, fake.disconnectCount)
    }

    @Test
    fun 自定义连接上仍按请求设置方法头超时与重定向() {
        val fake = FakeConnection(URL("http://gw.example/x"))
        val transport = JdkHttpTransport { fake }

        transport.execute(
            HttpRequest(
                url = "http://gw.example/x",
                method = "GET",
                headers = mapOf("User-Agent" to "ua", "Accept" to "*/*"),
                followRedirects = false,
                timeoutMs = 3_000,
            )
        )

        assertEquals("GET", fake.requestMethod)
        assertEquals("ua", fake.getRequestProperty("User-Agent"))
        assertEquals("*/*", fake.getRequestProperty("Accept"))
        assertFalse(fake.instanceFollowRedirects)
        assertEquals(3_000, fake.connectTimeout)
        assertEquals(3_000, fake.readTimeout)
    }

    @Test
    fun 大响应码从errorStream读body() {
        val fake = FakeConnection(URL("http://gw.example/x"), code = 500, errorBody = "oops")
        val response = JdkHttpTransport { fake }.execute(HttpRequest(url = "http://gw.example/x"))
        assertEquals(500, response.code)
        assertEquals("oops", response.body)
    }

    @Test
    fun 打开连接抛异常包成TransportException() {
        val transport = JdkHttpTransport { throw IllegalStateException("wifi 网络已断开") }
        try {
            transport.execute(HttpRequest(url = "http://gw.example/x"))
            fail("应当抛出 TransportException")
        } catch (e: TransportException) {
            assertNotNull(e.message)
            assertTrue(e.message!!.contains("无法创建连接"))
        }
    }
}
