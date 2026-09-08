package com.brukb.zerotier.proxy

import com.brukb.zerotier.data.model.ZerotierBNetwork
import com.brukb.zerotier.ztlib.ZtNetworkStatus
import java.net.InetAddress

data class RouteDecision(
    val useZeroTier: Boolean,
    val networkId: Long? = null,
    val block: Boolean = false,
    val reason: String = "",
)

class RouteResolver {
    private data class NetworkRoutes(
        val networkId: Long,
        val config: ZerotierBNetwork,
        val prefixes: List<IpPrefix>,
    )

    private val networks = mutableMapOf<Long, NetworkRoutes>()
    private var onLinkPrefixes: List<IpPrefix> = emptyList()

    @Synchronized
    fun setOnLinkPrefixes(prefixes: List<IpPrefix>) {
        onLinkPrefixes = prefixes.toList()
    }

    @Synchronized
    fun updateNetwork(config: ZerotierBNetwork, status: ZtNetworkStatus) {
        if (status.status != ZtNetworkStatus.Status.OK) {
            networks.remove(config.networkIdLong())
            return
        }
        val prefixes = buildPrefixes(config, status)
        networks[config.networkIdLong()] = NetworkRoutes(config.networkIdLong(), config, prefixes)
    }

    @Synchronized
    fun removeNetwork(networkId: Long) {
        networks.remove(networkId)
    }

    @Synchronized
    fun clear() {
        networks.clear()
        onLinkPrefixes = emptyList()
    }

    @Synchronized
    fun resolveHost(host: String, resolvedAddresses: List<InetAddress>): RouteDecision {
        if (resolvedAddresses.any { addr ->
                val ip = addr.hostAddress
                ip != null && isOnLink(ip)
            }
        ) {
            return RouteDecision(useZeroTier = false, reason = "on-link uplink")
        }
        if (networks.isEmpty()) {
            return RouteDecision(useZeroTier = false, reason = "no networks")
        }
        var best: RouteDecision? = null
        var bestPrefix = -1
        var bestPriority = Int.MAX_VALUE
        for (address in resolvedAddresses) {
            val decision = resolveAddress(address)
            if (decision.useZeroTier) {
                val prefixLen = prefixLengthFor(address.hostAddress ?: continue, decision.networkId)
                val priority = priorityFor(decision.networkId)
                if (prefixLen > bestPrefix || (prefixLen == bestPrefix && priority < bestPriority)) {
                    bestPrefix = prefixLen
                    bestPriority = priority
                    best = decision
                }
            }
        }
        if (best != null) return best
        return RouteDecision(useZeroTier = false, reason = "default outside")
    }

    @Synchronized
    fun resolveAddress(address: InetAddress): RouteDecision {
        val host = address.hostAddress ?: return RouteDecision(useZeroTier = false)
        return resolveIpString(host)
    }

    @Synchronized
    fun resolveIpString(ip: String): RouteDecision {
        if (!IpPrefix.isIpLiteral(ip)) {
            return RouteDecision(useZeroTier = false, reason = "not an ip")
        }
        if (isOnLink(ip)) {
            return RouteDecision(useZeroTier = false, reason = "on-link uplink")
        }
        if (networks.isEmpty()) {
            return RouteDecision(useZeroTier = false, reason = "no networks")
        }
        var bestNetworkId: Long? = null
        var bestPrefix = -1
        var bestPriority = Int.MAX_VALUE
        for ((networkId, routes) in networks) {
            for (prefix in routes.prefixes) {
                if (prefix.contains(ip) && prefix.prefixLength > bestPrefix) {
                    bestPrefix = prefix.prefixLength
                    bestNetworkId = networkId
                    bestPriority = routes.config.routePriority
                } else if (prefix.contains(ip) && prefix.prefixLength == bestPrefix) {
                    val priority = routes.config.routePriority
                    if (priority < bestPriority) {
                        bestNetworkId = networkId
                        bestPriority = priority
                    }
                }
            }
        }
        if (bestNetworkId != null) {
            if (isOnLink(ip)) {
                return RouteDecision(useZeroTier = false, reason = "on-link uplink")
            }
            return RouteDecision(
                useZeroTier = true,
                networkId = bestNetworkId,
                reason = "longest-prefix match",
            )
        }
        return RouteDecision(useZeroTier = false, reason = "outside")
    }

    @Synchronized
    private fun isOnLink(ip: String): Boolean = onLinkPrefixes.any { it.contains(ip) }

    @Synchronized
    private fun prefixLengthFor(ip: String, networkId: Long?): Int {
        if (networkId == null) return 0
        val routes = networks[networkId]?.prefixes.orEmpty()
        return routes.filter { it.contains(ip) }.maxOfOrNull { it.prefixLength } ?: 0
    }

    @Synchronized
    private fun priorityFor(networkId: Long?): Int {
        if (networkId == null) return Int.MAX_VALUE
        return networks[networkId]?.config?.routePriority ?: Int.MAX_VALUE
    }

    private fun buildPrefixes(config: ZerotierBNetwork, status: ZtNetworkStatus): List<IpPrefix> {
        val prefixes = mutableListOf<IpPrefix>()
        status.assignedAddresses.forEach { addr ->
            runCatching { prefixes.add(IpPrefix.parse(normalizeCidr(addr))) }
        }
        if (config.allowManaged) {
            status.routes.forEach { route ->
                if (shouldIncludeRoute(route, config)) {
                    runCatching { prefixes.add(IpPrefix.parse(normalizeCidr(route))) }
                }
            }
        }
        return prefixes.distinctBy { "${it.networkAddress.contentHashCode()}/${it.prefixLength}" }
    }

    private fun normalizeCidr(addr: String): String {
        return when {
            addr.contains('/') -> addr
            addr.contains(':') -> "$addr/128"
            else -> "$addr/32"
        }
    }

    private fun shouldIncludeRoute(cidr: String, config: ZerotierBNetwork): Boolean {
        if (isDefaultRoute(cidr)) return config.allowDefault
        val ip = cidr.substringBefore('/')
        if (IpClassification.isPrivateOrLocal(ip)) return true
        return config.allowGlobal
    }

    private fun isDefaultRoute(cidr: String): Boolean {
        return cidr.startsWith("0.0.0.0/0") || cidr == "::/0" || cidr.startsWith("::/0")
    }
}

data class IpPrefix(
    val networkAddress: ByteArray,
    val prefixLength: Int,
    val isIpv6: Boolean,
) {
    fun contains(ip: String): Boolean {
        if (!isIpLiteral(ip)) return false
        val address = InetAddress.getByName(ip)
        val target = address.address
        if (target.size != networkAddress.size) return false
        var bitsRemaining = prefixLength
        for (i in target.indices) {
            if (bitsRemaining <= 0) break
            val mask = if (bitsRemaining >= 8) 0xFF else (0xFF shl (8 - bitsRemaining)) and 0xFF
            if ((target[i].toInt() and mask) != (networkAddress[i].toInt() and mask)) {
                return false
            }
            bitsRemaining -= 8
        }
        return true
    }

    companion object {
        fun isIpLiteral(value: String): Boolean {
            val host = value.removePrefix("[").removeSuffix("]")
            if (host.contains(':')) {
                return host.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
            }
            val parts = host.split('.')
            if (parts.size != 4) return false
            return parts.all { part ->
                part.isNotEmpty() &&
                    part.length <= 3 &&
                    part.all { it in '0'..'9' } &&
                    part.toInt() in 0..255
            }
        }

        fun parse(cidr: String): IpPrefix {
            val parts = cidr.split('/')
            val address = InetAddress.getByName(parts[0])
            val prefix = parts.getOrNull(1)?.toInt()
                ?: if (address.address.size == 16) 128 else 32
            return IpPrefix(address.address, prefix, address.address.size == 16)
        }
    }
}

object IpClassification {
    fun isPrivateOrLocal(ip: String): Boolean {
        val address = runCatching { InetAddress.getByName(ip) }.getOrNull() ?: return false
        if (address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress) {
            return true
        }
        val bytes = address.address
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            return when {
                b0 == 10 -> true
                b0 == 172 && b1 in 16..31 -> true
                b0 == 192 && b1 == 168 -> true
                b0 == 169 && b1 == 254 -> true
                else -> false
            }
        }
        return address.isMulticastAddress || bytes[0] == 0xfd.toByte()
    }
}
