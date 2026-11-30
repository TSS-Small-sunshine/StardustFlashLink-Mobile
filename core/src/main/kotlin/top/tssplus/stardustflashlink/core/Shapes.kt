package top.tssplus.stardustflashlink.core

/**
 * 形状校验：只接受「确定合法」的值，其余一律当空串。
 *
 * 教训来自 StardustFlashLink 2.x：网关返回的数据不能直接拼进登录 URL，
 * 必须过白名单校验，否则会拼出脏参数或被注入。
 */
object Shapes {

    private val IPV4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
    private val MAC12 = Regex("^[0-9A-Fa-f]{12}$")
    private val AC_NAME = Regex("^[A-Za-z0-9_.-]{1,64}$")

    /** 合法 IPv4 返回原值，否则空串。 */
    fun ipv4OrEmpty(value: String?): String {
        val v = value?.trim().orEmpty()
        val m = IPV4.matchEntire(v) ?: return ""
        val ok = m.groupValues.drop(1).all { part ->
            val n = part.toIntOrNull()
            n != null && n in 0..255
        }
        return if (ok) v else ""
    }

    /**
     * MAC 归一：去分隔符、转小写。
     * 浏览器实际发的是 ba3d187248f9 这种形式，所以这里跟浏览器保持一致。
     */
    fun normalizeMac(value: String?): String {
        val v = value?.trim()?.replace(":", "")?.replace("-", "")?.lowercase().orEmpty()
        return if (MAC12.matches(v)) v else ""
    }

    /** AC 名走白名单：字母/数字/下划线/点/短横线，最长 64。 */
    fun acNameOrEmpty(value: String?): String {
        val v = value?.trim().orEmpty()
        return if (AC_NAME.matches(v)) v else ""
    }
}
