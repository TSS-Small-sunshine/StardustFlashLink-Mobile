package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AccountSuffixTest {

    @Test
    fun 白名单与PC版一致() {
        assertEquals(listOf("", "@yd", "@dx", "@lt"), AccountSuffix.ALLOWED)
    }

    @Test
    fun 白名单内的值原样通过() {
        assertEquals("", AccountSuffix.normalize(""))
        assertEquals("@yd", AccountSuffix.normalize("@yd"))
        assertEquals("@dx", AccountSuffix.normalize("@dx"))
        assertEquals("@lt", AccountSuffix.normalize("@lt"))
    }

    @Test
    fun 大小写与首尾空白被归一() {
        assertEquals("@yd", AccountSuffix.normalize("@YD"))
        assertEquals("@dx", AccountSuffix.normalize("  @Dx  "))
    }

    @Test
    fun 非法值降级为空串() {
        assertEquals("", AccountSuffix.normalize("@xx"))
        assertEquals("", AccountSuffix.normalize("@ydx"))
        assertEquals("", AccountSuffix.normalize("yd"))
        assertEquals("", AccountSuffix.normalize(null))
    }
}

