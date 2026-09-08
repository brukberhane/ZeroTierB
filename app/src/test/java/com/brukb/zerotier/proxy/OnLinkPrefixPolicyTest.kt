package com.brukb.zerotier.proxy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class OnLinkPrefixPolicyTest {
    @Test
    fun lanAddressIncluded() {
        assertTrue(
            OnLinkPrefixPolicy.shouldInclude(
                InetAddress.getByName("192.168.69.105"),
                24,
            ),
        )
    }

    @Test
    fun loopbackExcluded() {
        assertFalse(
            OnLinkPrefixPolicy.shouldInclude(
                InetAddress.getByName("127.0.0.1"),
                8,
            ),
        )
    }

    @Test
    fun linkLocalExcluded() {
        assertFalse(
            OnLinkPrefixPolicy.shouldInclude(
                InetAddress.getByName("fe80::1"),
                64,
            ),
        )
    }

    @Test
    fun defaultRouteExcluded() {
        assertFalse(
            OnLinkPrefixPolicy.shouldInclude(
                InetAddress.getByName("8.8.8.8"),
                0,
            ),
        )
    }

    @Test
    fun hostRouteIncluded() {
        assertTrue(
            OnLinkPrefixPolicy.shouldInclude(
                InetAddress.getByName("10.0.0.1"),
                32,
            ),
        )
    }
}
