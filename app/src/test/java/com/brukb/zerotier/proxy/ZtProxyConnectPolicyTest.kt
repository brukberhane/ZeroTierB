package com.brukb.zerotier.proxy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ZtProxyConnectPolicyTest {
    @Test
    fun canOpenWhenRouteWantsZtAndTransportReady() {
        assertTrue(ZtProxyConnectPolicy.canOpenZeroTierSocket(true, true))
    }

    @Test
    fun cannotOpenWhenTransportNotReady() {
        assertFalse(ZtProxyConnectPolicy.canOpenZeroTierSocket(true, false))
    }

    @Test
    fun cannotOpenWhenRouteDoesNotWantZt() {
        assertFalse(ZtProxyConnectPolicy.canOpenZeroTierSocket(false, true))
    }

    @Test
    fun fallbackOnSocketCreateError() {
        assertTrue(
            ZtProxyConnectPolicy.shouldFallbackToUplink(
                IOException("Error while creating socket (-113)"),
            ),
        )
    }

    @Test
    fun noFallbackOnConnectTimeout() {
        assertFalse(
            ZtProxyConnectPolicy.shouldFallbackToUplink(
                IOException("Error while connecting to remote host (-2)"),
            ),
        )
    }
}
