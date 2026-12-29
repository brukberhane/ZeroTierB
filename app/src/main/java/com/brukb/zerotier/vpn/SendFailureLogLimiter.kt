package com.brukb.zerotier.vpn

import java.util.concurrent.atomic.AtomicLong

/**
 * Rate-limits a repeating failure log while keeping frequency visible: the first
 * failure logs immediately, further failures inside [windowMs] are counted, and
 * the first failure after the window logs again carrying total + suppressed
 * (since the last logged line) counts.
 */
internal class SendFailureLogLimiter(
    private val windowMs: Long,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Counts(val total: Long, val suppressed: Long)

    private val total = AtomicLong(0)
    private val windowStart = AtomicLong(-1)
    private val lastLoggedTotal = AtomicLong(0)

    /** Records a failure. Returns counts when a line should be logged, else null. */
    fun record(): Counts? {
        val n = total.incrementAndGet()
        val now = clock()
        while (true) {
            val start = windowStart.get()
            if (start >= 0 && now - start < windowMs) return null
            if (windowStart.compareAndSet(start, now)) {
                val lastLogged = lastLoggedTotal.get()
                lastLoggedTotal.set(n)
                return Counts(total = n, suppressed = n - lastLogged - 1)
            }
        }
    }
}
