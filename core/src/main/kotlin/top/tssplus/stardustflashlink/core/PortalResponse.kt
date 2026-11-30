package top.tssplus.stardustflashlink.core

/** 登录结果分类。界面文案与重试策略都按这个分支走。 */
sealed interface LoginOutcome {
    /** 认证成功。 */
    data object Success : LoginOutcome

    /** 已经在线（部分 AC 会这样回），视同成功，不要反复重登。 */
    data object AlreadyOnline : LoginOutcome

    /** 「AC认证失败」：登录参数（MAC / AC IP / AC 名）不对，应重新发现参数后重试一次。 */
    data object AcAuthFailed : LoginOutcome

    /** 账号/密码相关错误，不要重试，提示用户检查配置。 */
    data object BadCredentials : LoginOutcome

    /** 「PC终端在线数已上限」：说明没带 terminal_type 或被归成 PC，属于实现错误。 */
    data object PcTerminalLimit : LoginOutcome

    /** 其它服务端消息。 */
    data class Failed(val message: String) : LoginOutcome
}

/**
 * JSONP 解析。网关返回形如 dr1003({"result":1,"msg":"..."});
 * 不引第三方 JSON 库，只取需要的三个字段。
 */
object PortalResponse {

    private val RESULT = Regex("\"result\"\\s*:\\s*(-?\\d+)")
    private val MSG = Regex("\"msg\"\\s*:\\s*\"([^\"]*)\"")
    private val RET_CODE = Regex("\"ret_code\"\\s*:\\s*(-?\\d+)")

    /** 从 JSONP / 裸 JSON 里抠出 {...}，失败返回 null。 */
    fun extractJsonp(text: String?): String? {
        val t = text?.trim().orEmpty()
        val start = t.indexOf('{')
        val end = t.lastIndexOf('}')
        return if (start >= 0 && end > start) t.substring(start, end + 1) else null
    }

    fun loginOutcome(text: String?): LoginOutcome {
        val json = extractJsonp(text) ?: return LoginOutcome.Failed("响应不是 JSONP")
        val result = RESULT.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: -1
        val msg = MSG.find(json)?.groupValues?.get(1).orEmpty()
        val retCode = RET_CODE.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: -1
        return when {
            result == 1 -> LoginOutcome.Success
            retCode == 2 || msg.contains("已在线") -> LoginOutcome.AlreadyOnline
            msg.contains("AC认证失败") -> LoginOutcome.AcAuthFailed
            msg.contains("PC终端在线数已上限") -> LoginOutcome.PcTerminalLimit
            msg.contains("密码") || msg.contains("校验") || msg.contains("账号") -> LoginOutcome.BadCredentials
            else -> LoginOutcome.Failed(msg.ifEmpty { "result=" + result })
        }
    }

    /** chkstatus 的在线判定：result == 1 表示在线。 */
    fun isOnline(text: String?): Boolean {
        val json = extractJsonp(text) ?: return false
        return RESULT.find(json)?.groupValues?.get(1)?.toIntOrNull() == 1
    }
}
