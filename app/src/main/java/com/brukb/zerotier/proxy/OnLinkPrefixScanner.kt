package com.brukb.zerotier.proxy

import android.net.ConnectivityManager
import android.net.NetworkCapabilities

class OnLinkPrefixScanner(private val connectivity: ConnectivityManager) {
    fun collectCidrs(): List<String> {
        val out = mutableListOf<String>()
        for (network in connectivity.allNetworks) {
            val caps = connectivity.getNetworkCapabilities(network) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            val linkProps = connectivity.getLinkProperties(network) ?: continue
            for (linkAddress in linkProps.linkAddresses) {
                val address = linkAddress.address
                val prefixLength = linkAddress.prefixLength
                if (!OnLinkPrefixPolicy.shouldInclude(address, prefixLength)) continue
                val host = address.hostAddress ?: continue
                out.add("$host/$prefixLength")
            }
        }
        return out.distinct()
    }
}
