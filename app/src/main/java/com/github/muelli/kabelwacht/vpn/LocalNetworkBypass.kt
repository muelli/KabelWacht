// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.vpn

import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import androidx.annotation.RequiresApi
import com.wireguard.config.Config
import java.net.InetAddress

/**
 * Keeps the local network reachable while a tunnel routes everything: traffic to the
 * private address ranges below leaves through the physical network instead of the tunnel.
 *
 * WireGuard's AllowedIPs can only add routes, never remove them, so with `0.0.0.0/0` the
 * LAN would be captured. Android 13 added [VpnService.Builder.excludeRoute] for exactly
 * this, which is why the feature needs [MIN_SDK].
 */
object LocalNetworkBypass {

    /** First Android version with [VpnService.Builder.excludeRoute]. */
    const val MIN_SDK = Build.VERSION_CODES.TIRAMISU

    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= MIN_SDK

    private val IPV4_PRIVATE = listOf(
        "10.0.0.0" to 8,
        "172.16.0.0" to 12,
        "192.168.0.0" to 16,
        "169.254.0.0" to 16,
    )

    private val IPV6_PRIVATE = listOf(
        "fc00::" to 7,
        "fe80::" to 10,
    )

    /**
     * The ranges to leave out of [config]'s routes.
     *
     * Only for an address family that [config] sends entirely through the tunnel (a `/0`
     * route); with narrower routes the user chose what goes through, and carving out
     * more could cut off the tunnel's own subnet.
     */
    fun excludedRanges(config: Config): List<Pair<InetAddress, Int>> {
        val routes = config.peers.flatMap { it.allowedIps }
        val ranges = buildList {
            if (routes.any { it.mask == 0 && it.address.address.size == 4 }) addAll(IPV4_PRIVATE)
            if (routes.any { it.mask == 0 && it.address.address.size == 16 }) addAll(IPV6_PRIVATE)
        }
        return ranges.map { (address, prefix) -> InetAddress.getByName(address) to prefix }
    }

    /**
     * Adds the exclusions for [config] to [builder]. Does nothing below [MIN_SDK].
     * A DNS server on one of the excluded ranges is left routed through the tunnel.
     */
    fun apply(config: Config, builder: VpnService.Builder) {
        if (!isSupported) return
        val dns = config.`interface`.dnsServers
        excludedRanges(config)
            .filter { (address, prefix) -> dns.none { covers(address, prefix, it) } }
            .forEach { (address, prefix) -> exclude(builder, address, prefix) }
    }

    @RequiresApi(MIN_SDK)
    private fun exclude(builder: VpnService.Builder, address: InetAddress, prefix: Int) {
        builder.excludeRoute(IpPrefix(address, prefix))
    }

    /** Whether [candidate] lies inside [network]/[prefix]. */
    internal fun covers(network: InetAddress, prefix: Int, candidate: InetAddress): Boolean {
        val net = network.address
        val addr = candidate.address
        if (net.size != addr.size) return false
        for (bit in 0 until prefix) {
            val mask = 0x80 shr (bit % 8)
            if ((net[bit / 8].toInt() and mask) != (addr[bit / 8].toInt() and mask)) return false
        }
        return true
    }
}
