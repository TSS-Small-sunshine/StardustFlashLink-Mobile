package top.tssplus.stardustflashlink.core

/**
 * 运营商后缀白名单。
 *
 * 校园网账号可能带运营商域名后缀（移动 @yd / 电信 @dx / 联通 @lt），
 * 空串表示普通账号。PC 版 `ALLOWED_SUFFIXES` 同源。
 *
 * 为什么要白名单：后缀会直接拼进 `user_account` 发给网关，
 * 放任用户随便填等于把任意字符串塞进认证参数（也更容易把账号写错）。
 */
object AccountSuffix {

    /** 空串 = 无后缀；其余三项与 PC 版逐字一致，大小写规范化后比较。 */
    val ALLOWED: List<String> = listOf("", "@yd", "@dx", "@lt")

    /** 只认白名单；任何非法值（含 null / 大小写变体无法归一）一律降级为空串，绝不抛。 */
    fun normalize(raw: String?): String {
        val value = raw?.trim()?.lowercase().orEmpty()
        return if (value in ALLOWED) value else ""
    }
}

