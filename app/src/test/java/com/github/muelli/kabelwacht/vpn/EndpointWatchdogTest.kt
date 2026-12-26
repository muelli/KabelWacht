// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.vpn

import com.github.muelli.kabelwacht.data.ConfigStore
import com.github.muelli.kabelwacht.data.TunnelProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class StallTrackerTest {

    // A sample taken at [at] (epoch ms) of a tunnel whose last handshake was at [handshakeAt].
    private fun stats(rx: Long, tx: Long, handshakeAt: Long?, at: Long = 0) = TunnelStatistics(
        tunnelName = "t",
        rxBytes = rx,
        txBytes = tx,
        lastHandshakeEpochMillis = handshakeAt,
        sampledAtMillis = at,
    )

    private val grace = 45_000L

    // The handshakes below happened at this epoch time, give or take.
    private val h = 1_000_000L

    private val tracker = StallTracker(
        stallGraceMillis = grace,
        staleHandshakeSeconds = 200,
        backoffMillis = listOf(30_000, 60_000),
    )

    @Test
    fun an_idle_tunnel_that_never_sent_anything_is_left_alone() {
        assertFalse(tracker.onSample(stats(0, 0, null), now = 0))
        assertFalse(tracker.onSample(stats(0, 0, null), now = grace * 10))
    }

    @Test
    fun a_tunnel_that_sends_without_ever_getting_a_handshake_is_stuck_after_the_grace_period() {
        assertFalse(tracker.onSample(stats(0, 148, null), now = 1_000))
        assertFalse(tracker.onSample(stats(0, 296, null), now = 1_000 + grace - 1))
        assertTrue(tracker.onSample(stats(0, 444, null), now = 1_000 + grace))
    }

    @Test
    fun a_recent_handshake_is_healthy_however_much_is_sent() {
        assertFalse(tracker.onSample(stats(500, 1_000, h, at = h + 10_000), now = 10_000))
        assertFalse(tracker.onSample(stats(500, 9_000, h, at = h + 100_000), now = 100_000))
        assertFalse(tracker.onSample(stats(500, 90_000, h, at = h + 190_000), now = 1_000_000))
    }

    @Test
    fun an_old_handshake_on_an_idle_tunnel_is_not_a_problem() {
        tracker.onSample(stats(500, 1_000, h, at = h + 5_000), now = 5_000)
        // Ten minutes on, nothing has been sent since: it just has not needed a handshake.
        assertFalse(tracker.onSample(stats(500, 1_000, h, at = h + 600_000), now = 600_000))
        assertFalse(tracker.onSample(stats(500, 1_000, h, at = h + 900_000), now = 900_000))
    }

    @Test
    fun an_old_handshake_with_more_sent_since_is_stuck_after_the_grace_period() {
        tracker.onSample(stats(500, 1_000, h, at = h + 5_000), now = 5_000)
        assertFalse(tracker.onSample(stats(500, 1_400, h, at = h + 300_000), now = 300_000))
        assertFalse(tracker.onSample(stats(500, 1_800, h, at = h + 344_999), now = 344_999))
        assertTrue(tracker.onSample(stats(500, 2_000, h, at = h + 345_000), now = 345_000))
    }

    @Test
    fun a_tunnel_that_was_used_and_went_quiet_is_not_a_problem() {
        // A session after a fresh handshake, traffic both ways...
        tracker.onSample(stats(500, 1_000, h, at = h + 5_000), now = 5_000)
        tracker.onSample(stats(5_000, 9_000, h, at = h + 100_000), now = 100_000)
        // ...the last exchange, the peer's keepalive included...
        tracker.onSample(stats(5_200, 9_300, h, at = h + 110_000), now = 110_000)
        // ...and then nothing for a quarter of an hour. The handshake is old and more was
        // sent since it, but everything was answered: no stall, however long this lasts.
        for (minute in 4..15) {
            val t = minute * 60_000L
            assertFalse(tracker.onSample(stats(5_200, 9_300, h, at = h + t), now = t))
            assertFalse(tracker.isStalled(t))
        }
    }

    @Test
    fun a_peer_that_goes_silent_after_a_session_is_stuck() {
        tracker.onSample(stats(5_000, 9_000, h, at = h + 100_000), now = 100_000)
        // The next things sent are not answered, and no handshake follows.
        assertFalse(tracker.onSample(stats(5_000, 9_200, h, at = h + 300_000), now = 300_000))
        assertTrue(tracker.onSample(stats(5_000, 9_400, h, at = h + 345_000), now = 345_000))
    }

    @Test
    fun the_traffic_that_wakes_an_idle_tunnel_does_not_count_when_the_handshake_follows() {
        tracker.onSample(stats(500, 1_000, h, at = h + 5_000), now = 5_000)
        // Traffic after ten idle minutes: stuck for the moment...
        assertFalse(tracker.onSample(stats(500, 1_200, h, at = h + 600_000), now = 600_000))
        // ...until the new handshake a few seconds later.
        val h2 = h + 608_000
        assertFalse(tracker.onSample(stats(700, 1_400, h2, at = h + 610_000), now = 610_000))
        assertFalse(tracker.onSample(stats(900, 1_800, h2, at = h + 658_000), now = 658_000))
    }

    @Test
    fun a_check_without_a_change_waits_longer_each_time() {
        assertFalse(tracker.onSample(stats(0, 100, null), now = 0))
        assertTrue(tracker.onSample(stats(0, 100, null), now = grace))

        tracker.checkedWithoutChange(now = grace)
        assertFalse(tracker.onSample(stats(0, 100, null), now = grace + 29_999))
        assertTrue(tracker.onSample(stats(0, 100, null), now = grace + 30_000))

        tracker.checkedWithoutChange(now = grace + 30_000)
        assertFalse(tracker.onSample(stats(0, 100, null), now = grace + 90_000 - 1))
        assertTrue(tracker.onSample(stats(0, 100, null), now = grace + 90_000))

        // The last interval stays the longest.
        val third = grace + 90_000
        tracker.checkedWithoutChange(now = third)
        assertFalse(tracker.onSample(stats(0, 100, null), now = third + 59_999))
        assertTrue(tracker.onSample(stats(0, 100, null), now = third + 60_000))
    }

    @Test
    fun a_handshake_ends_the_stall_and_starts_the_backoff_over() {
        assertFalse(tracker.onSample(stats(0, 200, null), now = 0))
        assertTrue(tracker.onSample(stats(0, 300, null), now = grace))
        tracker.checkedWithoutChange(now = grace)

        // The peer answered after all.
        assertFalse(tracker.onSample(stats(100, 400, h, at = h + 1_000), now = grace + 5_000))

        // Stuck again later: the first interval applies again, not the second.
        assertFalse(tracker.onSample(stats(100, 500, h, at = h + 400_000), now = 500_000))
        assertTrue(tracker.onSample(stats(100, 600, h, at = h + 450_000), now = 550_000))
        tracker.checkedWithoutChange(now = 550_000)
        assertFalse(tracker.onSample(stats(100, 700, h, at = h + 479_999), now = 579_999))
        assertTrue(tracker.onSample(stats(100, 700, h, at = h + 480_000), now = 580_000))
    }

    @Test
    fun counters_that_start_over_mean_a_new_tunnel() {
        val slow = StallTracker(stallGraceMillis = grace, staleHandshakeSeconds = 200, backoffMillis = listOf(600_000))
        assertFalse(slow.onSample(stats(0, 500, null), now = 0))
        assertTrue(slow.onSample(stats(0, 600, null), now = grace))
        slow.checkedWithoutChange(now = grace)

        // Restarted: the counters are back at zero, so the long wait no longer applies.
        assertFalse(slow.onSample(stats(0, 0, null), now = grace + 1))
        assertFalse(slow.onSample(stats(0, 148, null), now = grace + 2))
        assertTrue(slow.onSample(stats(0, 296, null), now = 2 * grace + 2))
    }
}

class EndpointWatchdogTest {

    private val config = ConfigStore.parse(
        """
        [Interface]
        PrivateKey = yAnz5TF+lXXJte14tji3zlMNq+hd2rYUIgJBgB3fBmk=
        Address = 10.0.0.2/32

        [Peer]
        PublicKey = xTIBA5rboUvnH4htodjb6e697QjLERt1NAB4mZqp8Dg=
        Endpoint = 192.95.5.69:51820
        AllowedIPs = 0.0.0.0/0
        """.trimIndent(),
    )
    private val profile = TunnelProfile("a", config)

    private val scope = CoroutineScope(Dispatchers.Default)

    @After
    fun stop() = scope.cancel()

    private val tunnels = FakeTunnels()
    private val lookups = AtomicInteger()
    private var answer: () -> List<String> = { listOf("203.0.113.7") }

    private val recovered = java.util.Collections.synchronizedList(mutableListOf<String>())
    @Volatile private var online = true

    // Looks stuck at once, and has a long wait between checks.
    private fun watchdog() = EndpointWatchdog(
        tunnels = tunnels,
        profiles = { name -> profile.takeIf { it.name == name } },
        resolver = object : HostResolver {
            override suspend fun resolve(host: String): List<String> {
                lookups.incrementAndGet()
                return answer()
            }
        },
        online = { online },
        onRecovered = { recovered += it },
        now = System::currentTimeMillis,
        pollMillis = 5,
        resolveTimeoutMillis = 1_000,
        newTracker = { StallTracker(stallGraceMillis = 0, staleHandshakeSeconds = 200, backoffMillis = listOf(60_000)) },
    )

    private fun start() {
        watchdog().observe(scope)
        tunnels.activeTunnel.value = "a"
    }

    private fun waitFor(what: String, condition: () -> Boolean) = runBlocking {
        withTimeout(5_000) { while (!condition()) delay(5) }
    }

    @Test
    fun an_endpoint_that_moved_gets_the_tunnel_reconnected() {
        tunnels.addresses = mapOf("vpn.example.org" to "198.51.100.1")
        answer = { listOf("203.0.113.7") }

        // Like the real thing, a reconnect brings the tunnel up with the address now answered.
        tunnels.addressAfterReconnect = "203.0.113.7"

        start()
        waitFor("a reconnect") { tunnels.reconnects.get() >= 1 }
        // Not again: the tunnel now uses the address the lookup returns.
        Thread.sleep(100)

        assertEquals(1, tunnels.reconnects.get())
        assertEquals(listOf("a"), tunnels.reconnected)
    }

    @Test
    fun an_endpoint_that_is_where_it_was_is_restarted_once_and_not_asked_again_at_once() {
        tunnels.addresses = mapOf("vpn.example.org" to "198.51.100.1")
        answer = { listOf("198.51.100.1", "2001:db8::1") }

        start()
        waitFor("a lookup") { lookups.get() >= 1 }
        Thread.sleep(150)

        // One lookup before the restart, one after it, then the long wait.
        assertEquals(2, lookups.get())
        assertEquals(1, tunnels.restarts.get())
        assertEquals(0, tunnels.reconnects.get())
    }

    @Test
    fun a_lookup_that_fails_is_no_reason_to_reconnect() {
        tunnels.addresses = mapOf("vpn.example.org" to "198.51.100.1")
        answer = { throw java.io.IOException("no network") }

        start()
        waitFor("a lookup") { lookups.get() >= 1 }
        Thread.sleep(100)

        assertEquals(0, tunnels.reconnects.get())
    }

    @Test
    fun a_lookup_that_answers_nothing_is_no_reason_to_reconnect() {
        tunnels.addresses = mapOf("vpn.example.org" to "198.51.100.1")
        answer = { emptyList() }

        start()
        waitFor("a lookup") { lookups.get() >= 1 }
        Thread.sleep(100)

        assertEquals(0, tunnels.reconnects.get())
    }

    @Test
    fun a_stalled_tunnel_with_literal_endpoints_is_restarted_only_once() {
        start()
        waitFor("a restart") { tunnels.restarts.get() >= 1 }
        Thread.sleep(150)

        assertEquals(1, tunnels.restarts.get())
        assertEquals(0, tunnels.reconnects.get())
        assertEquals(0, lookups.get())
    }

    @Test
    fun without_a_network_the_restart_is_saved_for_later() {
        online = false
        start()
        Thread.sleep(150)
        assertEquals(0, tunnels.restarts.get())
    }

    @Test
    fun a_handshake_right_after_the_restart_is_reported_and_allows_another() {
        var handshakeAt: Long? = null
        var rx = 0L
        var tx = 296L
        tunnels.stats = {
            val now = System.currentTimeMillis()
            tx += 148 // Keeps sending, answered or not.
            TunnelStatistics("a", rx, tx, handshakeAt, now)
        }

        start()
        waitFor("a restart") { tunnels.restarts.get() >= 1 }
        rx = 100
        handshakeAt = System.currentTimeMillis() + 1
        waitFor("the report") { recovered.isNotEmpty() }
        assertEquals(listOf("a"), recovered)

        // Much later it stalls again: the handshake is old and sending goes unanswered.
        handshakeAt = System.currentTimeMillis() - 600_000
        waitFor("a second restart") { tunnels.restarts.get() >= 2 }
    }

    @Test
    fun a_healthy_tunnel_is_not_looked_up() {
        tunnels.addresses = mapOf("vpn.example.org" to "198.51.100.1")
        tunnels.stats = { TunnelStatistics("a", 900, 800, System.currentTimeMillis() - 5_000, System.currentTimeMillis()) }

        start()
        Thread.sleep(150)

        assertEquals(0, lookups.get())
        assertEquals(0, tunnels.reconnects.get())
    }

    @Test
    fun a_failed_reconnect_does_not_stop_the_watching() {
        tunnels.addresses = mapOf("vpn.example.org" to "198.51.100.1")
        tunnels.failReconnect = true

        start()

        // Tried again after the failure, so the watching survived it.
        waitFor("a second reconnect attempt") { tunnels.reconnects.get() >= 2 }
    }
}

private class FakeTunnels : EndpointTunnels {
    override val activeTunnel = MutableStateFlow<String?>(null)
    override val unexpectedlyDown: SharedFlow<String> = MutableSharedFlow()

    @Volatile var addresses: Map<String, String> = emptyMap()
    @Volatile var failReconnect = false

    // The address every hostname endpoint is in use with after a successful reconnect.
    @Volatile var addressAfterReconnect: String? = null

    // Sent without ever being answered.
    @Volatile var stats: () -> TunnelStatistics = { TunnelStatistics("a", 0, 296, null, 0) }

    val sampleCount = AtomicInteger()
    val reconnects = AtomicInteger()
    val reconnected = java.util.Collections.synchronizedList(mutableListOf<String>())

    override suspend fun statistics(name: String): TunnelStatistics? {
        sampleCount.incrementAndGet()
        return stats()
    }

    override fun endpointsInUse(name: String): Map<String, String> = addresses

    val restarts = AtomicInteger()

    override suspend fun restart(profile: TunnelProfile) {
        restarts.incrementAndGet()
    }

    override suspend fun reconnect(profile: TunnelProfile) {
        // Recorded before counted: a test that waits for the count then reads the list.
        reconnected += profile.name
        try {
            if (failReconnect) throw IllegalStateException("cannot bring it up")
            addressAfterReconnect?.let { new -> addresses = addresses.mapValues { new } }
        } finally {
            reconnects.incrementAndGet()
        }
    }
}
