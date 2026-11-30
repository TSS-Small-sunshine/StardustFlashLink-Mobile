package top.tssplus.stardustflashlink.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BackoffTest {

    @Test
    fun 逐级递增并封顶() {
        val b = Backoff()
        assertEquals(5, b.nextDelaySeconds())
        assertEquals(10, b.nextDelaySeconds())
        assertEquals(30, b.nextDelaySeconds())
        assertEquals(60, b.nextDelaySeconds())
        assertEquals(300, b.nextDelaySeconds())
        assertEquals(300, b.nextDelaySeconds())
    }

    @Test
    fun 成功后清零() {
        val b = Backoff()
        b.nextDelaySeconds()
        b.nextDelaySeconds()
        b.reset()
        assertEquals(0, b.attempts)
        assertEquals(5, b.nextDelaySeconds())
    }
}
