package com.brukb.zerotier.proxy

import java.net.InetAddress

object OnLinkPrefixPolicy {
    fun shouldInclude(address: InetAddress, prefixLength: Int): Boolean {
        val maxBits = address.address.size * 8
        if (prefixLength <= 0 || prefixLength > maxBits) return false
        if (address.isLoopbackAddress || address.isLinkLocalAddress) return false
        if (address.isAnyLocalAddress || address.isMulticastAddress) return false
        return true
    }
}
