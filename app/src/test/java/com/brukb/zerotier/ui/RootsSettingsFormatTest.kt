package com.brukb.zerotier.ui

import com.brukb.zerotier.connection.NodeLifecycleStatus
import com.brukb.zerotier.data.LivePlanetSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class RootsSettingsFormatTest {
    @Test
    fun latchAndAirgapSwitch_visibilityMatrix() {
        assertTrue(rootsLatchVisible(0))
        assertFalse(rootsAirgapSwitchVisible(0, latchOn = false))

        assertTrue(rootsLatchVisible(0))
        assertTrue(rootsAirgapSwitchVisible(0, latchOn = true))

        assertFalse(rootsLatchVisible(1))
        assertTrue(rootsAirgapSwitchVisible(1, latchOn = false))

        assertFalse(rootsLatchVisible(1))
        assertTrue(rootsAirgapSwitchVisible(1, latchOn = true))
    }

    @Test
    fun planetControl_hiddenUntilCustomBlob() {
        assertFalse(rootsPlanetControlVisible(false))
        assertFalse(rootsPlanetControlEnabled(false, airgap = false))
        assertFalse(rootsPlanetControlEnabled(false, airgap = true))
    }

    @Test
    fun planetControl_enabledWhenCustomAndNotAirgap() {
        assertTrue(rootsPlanetControlVisible(true))
        assertTrue(rootsPlanetControlEnabled(true, airgap = false))
        assertFalse(rootsPlanetControlEnabled(true, airgap = true))
    }

    @Test
    fun heroWaiting_onlyStartingDummy() {
        assertTrue(heroRootsWaitingVisible(NodeLifecycleStatus.STARTING, LivePlanetSource.DUMMY))
        assertFalse(heroRootsWaitingVisible(NodeLifecycleStatus.STARTING, LivePlanetSource.EARTH))
        assertFalse(heroRootsWaitingVisible(NodeLifecycleStatus.ONLINE, LivePlanetSource.DUMMY))
    }

    @Test
    fun readCappedBytes_okAtLimit() {
        val bytes = byteArrayOf(1, 2, 3)
        val result = readCappedBytes(ByteArrayInputStream(bytes), maxBytes = 3)
        assertTrue(result is CappedRead.Ok)
        assertArrayEquals(bytes, (result as CappedRead.Ok).bytes)
    }

    @Test
    fun readCappedBytes_tooLargeOverLimit() {
        val result = readCappedBytes(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)), maxBytes = 3)
        assertTrue(result is CappedRead.TooLarge)
    }
}
