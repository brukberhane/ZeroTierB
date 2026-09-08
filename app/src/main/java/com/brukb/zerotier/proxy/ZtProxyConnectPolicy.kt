package com.brukb.zerotier.proxy

object ZtProxyConnectPolicy {
    fun canOpenZeroTierSocket(routeWantsZt: Boolean, transportReady: Boolean): Boolean =
        routeWantsZt && transportReady

    fun shouldFallbackToUplink(error: Exception): Boolean {
        val msg = error.message ?: return false
        if ("creating socket" in msg) return true
        if ("(-113)" in msg) return true
        return false
    }
}
