package com.brukb.zerotier.ui

import com.brukb.zerotier.connection.NodeLifecycleStatus
import com.brukb.zerotier.data.LivePlanetSource
import java.io.InputStream

fun rootsLatchVisible(moonCount: Int): Boolean = moonCount == 0

fun rootsAirgapSwitchVisible(moonCount: Int, latchOn: Boolean): Boolean =
    moonCount >= 1 || latchOn

fun rootsPlanetControlVisible(customPresent: Boolean): Boolean = customPresent

fun rootsPlanetControlEnabled(customPresent: Boolean, airgap: Boolean): Boolean =
    customPresent && !airgap

fun heroRootsWaitingVisible(
    lifecycle: NodeLifecycleStatus,
    liveSource: LivePlanetSource,
): Boolean = lifecycle == NodeLifecycleStatus.STARTING && liveSource == LivePlanetSource.DUMMY

sealed class CappedRead {
    class Ok(val bytes: ByteArray) : CappedRead()

    data object TooLarge : CappedRead()
}

fun readCappedBytes(input: InputStream, maxBytes: Int): CappedRead {
    val buf = ByteArray(maxBytes + 1)
    var n = 0
    while (n < buf.size) {
        val r = input.read(buf, n, buf.size - n)
        if (r < 0) break
        n += r
    }
    if (n > maxBytes) return CappedRead.TooLarge
    return CappedRead.Ok(buf.copyOf(n))
}
