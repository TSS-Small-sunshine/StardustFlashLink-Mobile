package top.tssplus.stardustflashlink.core

/**
 * 日志 / 异常文案脱敏。
 *
 * 为什么必须有：登录是 GET，`user_password` 就在 query 里（见 docs/认证协议.md）。
 * JDK 的 HttpURLConnection 在连接失败时会把**整条 URL** 塞进异常消息，
 * 于是密码会原样落进日志文件 —— PC 版 2.1.0.0 的 P7-2 事故就是这么发生的。
 * 所以任何要落盘 / 要给用户看的错误文本都必须先过这里。
 */
object SecretScrubber {

    /** 带协议的整条 URL：先整体打掉，里面夹的密码参数自然也没了。 */
    private val URL = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    /** 参数名长的写在前，避免 `user_password=` 被 `password=` 抢先吃掉半截。 */
    private val SECRET_PARAM = Regex("""(?i)(user_password|upass|password)=[^&\s]*""")

    /** 日志是一行一条，换行会破坏后续解析（LogEvents.parse 只认单行）。 */
    private val LINE_BREAK = Regex("""\r\n|\r|\n""")

    /** URL → `<url>`；password / user_password / upass → `***`；换行压成空格；null 按空串。 */
    fun scrub(text: String?): String {
        if (text == null) return ""
        var out = URL.replace(text, "<url>")
        out = SECRET_PARAM.replace(out) { match -> match.groupValues[1] + "=***" }
        return LINE_BREAK.replace(out, " ")
    }

    /**
     * 账号打码：保留首尾各 2 位，中间用 `*` 填满。
     * 长度 ≤4 时首尾一保留就等于没打码，所以整串打码（长度仍可见，不算敏感信息）。
     */
    fun maskAccount(account: String?): String {
        val value = account?.trim().orEmpty()
        if (value.isEmpty()) return ""
        if (value.length <= 4) return "*".repeat(value.length)
        return value.take(2) + "*".repeat(value.length - 4) + value.takeLast(2)
    }
}

