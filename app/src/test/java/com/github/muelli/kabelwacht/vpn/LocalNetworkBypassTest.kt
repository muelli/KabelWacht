// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.vpn

import com.github.muelli.kabelwacht.data.ConfigStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class LocalNetworkBypassTest {

    private fun config(allowedIps: String, dns: String = "1.1.1.1") = ConfigStore.parse(
        """
        [Interface]
        PrivateKey = yAnz5TF+lXXJte14tji3zlMNq+hd2rYUIgJBgB3fBmk=
        Address = 10.0.0.2/32
        DNS = $dns

        [Peer]
        PublicKey = xTIBA5rboUvnH4htodjb6e697QjLERt1NAB4mZqp8Dg=
        Endpoint = 192.95.5.69:51820
        AllowedIPs = $allowedIps
        """.trimIndent(),
    )

    private fun ranges(allowedIps: String) =
        LocalNetworkBypass.excludedRanges(config(allowedIps)).map { (a, p) -> "${a.hostAddress}/$p" }

    @Test
    fun ipv4_default_route_excludes_the_private_ipv4_ranges() {
        assertEquals(
            listOf("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "169.254.0.0/16"),
            ranges("0.0.0.0/0"),
        )
    }

    @Test
    fun ipv6_default_route_excludes_the_private_ipv6_ranges() {
        assertEquals(listOf("fc00:0:0:0:0:0:0:0/7", "fe80:0:0:0:0:0:0:0/10"), ranges("::/0"))
    }

    @Test
    fun both_default_routes_exclude_both_families() {
        assertEquals(6, ranges("0.0.0.0/0, ::/0").size)
    }

    @Test
    fun narrow_routes_exclude_nothing() {
        assertTrue(ranges("10.0.0.0/24, 192.168.50.0/24, fd00::/64").isEmpty())
    }

    @Test
    fun an_ipv4_default_route_leaves_ipv6_alone() {
        assertTrue(ranges("0.0.0.0/0, fd00::/64").none { it.startsWith("f") })
    }

    @Test
    fun covers_matches_addresses_inside_a_range_only() {
        val net = InetAddress.getByName("192.168.0.0")
        assertTrue(LocalNetworkBypass.covers(net, 16, InetAddress.getByName("192.168.1.1")))
        assertFalse(LocalNetworkBypass.covers(net, 16, InetAddress.getByName("192.169.0.1")))
        val range172 = InetAddress.getByName("172.16.0.0")
        assertTrue(LocalNetworkBypass.covers(range172, 12, InetAddress.getByName("172.31.255.255")))
        assertFalse(LocalNetworkBypass.covers(range172, 12, InetAddress.getByName("172.32.0.1")))
    }

    @Test
    fun covers_never_matches_across_address_families() {
        assertFalse(
            LocalNetworkBypass.covers(
                InetAddress.getByName("10.0.0.0"), 8, InetAddress.getByName("fc00::1"),
            ),
        )
    }
}
