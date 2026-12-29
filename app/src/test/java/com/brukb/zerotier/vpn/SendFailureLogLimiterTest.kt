package com.brukb.zerotier.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SendFailureLogLimiterTest {

    private class FakeClock(var now: Long = 0L) {
        fun advance(ms: Long) {
            now += ms
        }
    }

    @Test
    fun `first failure logs immediately`() {
        val limiter = SendFailureLogLimiter(60_000)
        assertEquals(SendFailureLogLimiter.Counts(total = 1, suppressed = 0), limiter.record())
    }

    @Test
    fun `failures inside window are suppressed`() {
        val clock = FakeClock()
        val limiter = SendFailureLogLimiter(60_000) { clock.now }

        assertEquals(SendFailureLogLimiter.Counts(1, 0), limiter.record())
        clock.advance(1_000)
        assertNull(limiter.record())
        clock.advance(58_999)
        assertNull(limiter.record())
    }

    @Test
    fun `first failure after window logs with counts`() {
        val clock = FakeClock()
        val limiter = SendFailureLogLimiter(60_000) { clock.now }

        limiter.record()
        clock.advance(1_000)
        limiter.record() // suppressed
        clock.advance(1_000)
        limiter.record() // suppressed
        clock.advance(60_000)
        assertEquals(SendFailureLogLimiter.Counts(total = 4, suppressed = 2), limiter.record())
    }

    @Test
    fun `suppressed count resets per logged line`() {
        val clock = FakeClock()
        val limiter = SendFailureLogLimiter(60_000) { clock.now }

        limiter.record() // logs (total 1)
        clock.advance(30_000)
        limiter.record() // suppressed
        clock.advance(30_000)
        limiter.record() // logs (total 3, suppressed 1)
        clock.advance(30_000)
        limiter.record() // suppressed
        clock.advance(30_000)
        assertEquals(SendFailureLogLimiter.Counts(total = 5, suppressed = 1), limiter.record())
    }

    @Test
    fun `window restarts after a logged line`() {
        val clock = FakeClock()
        val limiter = SendFailureLogLimiter(60_000) { clock.now }

        limiter.record()
        clock.advance(60_000)
        limiter.record() // logs, restarts window
        clock.advance(1_000)
        assertNull(limiter.record())
    }

    @Test
    fun `zero window logs every failure`() {
        val limiter = SendFailureLogLimiter(0)
        assertEquals(SendFailureLogLimiter.Counts(1, 0), limiter.record())
        assertEquals(SendFailureLogLimiter.Counts(2, 0), limiter.record())
        assertEquals(SendFailureLogLimiter.Counts(3, 0), limiter.record())
    }
}
