// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.github.muelli.kabelwacht.MainActivity
import com.github.muelli.kabelwacht.R
import com.github.muelli.kabelwacht.util.TrafficFormat
import com.github.muelli.kabelwacht.vpn.TunnelSource
import com.github.muelli.kabelwacht.vpn.TunnelStatistics
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The app's own notifications, apart from the automation service's:
 *
 * - an ongoing **status** notification while a tunnel is up — its small icon is
 *   what tells, from the status bar, that the VPN is on — with live traffic and
 *   a Disconnect action;
 * - **alerts** when a tunnel could not be brought up without the user watching
 *   (automation, always-on), was stopped by the system or another VPN app, or
 *   is up but its peer does not answer — each of the three on its own channel.
 *
 * Posted through the platform [NotificationManager], which silently drops them
 * while the user has not granted notification permission.
 */
class TunnelNotifier(
    context: Context,
    private val tunnels: TunnelSource,
) {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(NotificationManager::class.java)
    private val power = this.context.getSystemService(PowerManager::class.java)

    init {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    STATUS_CHANNEL_ID,
                    this.context.getString(R.string.status_notification_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = this@TunnelNotifier.context.getString(R.string.status_notification_channel_desc)
                    setShowBadge(false)
                },
                alertChannel(ALERTS_CHANNEL_ID, R.string.alerts_notification_channel, R.string.alerts_notification_channel_desc),
                alertChannel(DROPPED_CHANNEL_ID, R.string.dropped_notification_channel, R.string.dropped_notification_channel_desc),
                alertChannel(SILENT_CHANNEL_ID, R.string.silent_notification_channel, R.string.silent_notification_channel_desc),
            ),
        )
    }

    // Each kind of alert has a channel of its own, so that sound, pop-up and
    // silencing can be set for each in the system settings.
    private fun alertChannel(
        id: String,
        name: Int,
        description: Int,
    ) = NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_DEFAULT).apply {
        this.description = context.getString(description)
    }

    // Tunnels whose automated connection failure was already reported.
    private val autoConnectReported: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Keep the status notification in step with the active tunnel, on [scope]. */
    fun observe(scope: CoroutineScope) {
        scope.launch {
            tunnels.activeTunnel.collectLatest { name ->
                if (name == null) {
                    manager.cancel(STATUS_NOTIFICATION_ID)
                    return@collectLatest
                }
                // Connected after all: whatever failure was reported is stale.
                autoConnectReported.remove(name)
                manager.cancel(name, ALERT_NOTIFICATION_ID)
                manager.notify(STATUS_NOTIFICATION_ID, statusNotification(name, null))
                // Refresh only while the screen is on.
                screenOn().collectLatest { on ->
                    while (on) {
                        // Re-posting also brings the notification back if it was swiped away
                        // (Android 14+ lets users dismiss even ongoing notifications).
                        manager.notify(STATUS_NOTIFICATION_ID, statusNotification(name, tunnels.statistics(name)))
                        delay(STATUS_REFRESH_MILLIS)
                    }
                }
            }
        }
        scope.launch {
            tunnels.unexpectedlyDown.collect { name ->
                alert(name, context.getString(R.string.alert_tunnel_dropped), channel = DROPPED_CHANNEL_ID)
            }
        }
    }

    /** An automated connection of [name] failed; a null [cause] means VPN consent is missing. */
    fun autoConnectFailed(
        name: String,
        cause: Throwable?,
    ) {
        if (!autoConnectReported.add(name)) return
        alert(
            name,
            if (cause == null) {
                context.getString(R.string.alert_no_vpn_consent)
            } else {
                context.getString(R.string.alert_auto_connect_failed, cause.reason())
            },
        )
    }

    /** [name] is up, but its peer does not answer, so nothing gets through. */
    fun peerSilent(name: String) {
        alert(
            name,
            context.getString(R.string.alert_peer_silent_text),
            title = context.getString(R.string.alert_peer_silent_title, name),
            id = PEER_SILENT_NOTIFICATION_ID,
            channel = SILENT_CHANNEL_ID,
        )
    }

    /** The peer of [name] answers again, or the tunnel is off: [peerSilent] no longer applies. */
    fun peerAnswered(name: String) {
        manager.cancel(name, PEER_SILENT_NOTIFICATION_ID)
    }

    /** Restarting [name] got it through again while always-on VPN is off: point that out. */
    fun suggestAlwaysOn(name: String) {
        val text = context.getString(R.string.always_on_hint_text)
        val settings =
            PendingIntent.getActivity(
                context,
                0,
                Intent(Settings.ACTION_VPN_SETTINGS),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        manager.notify(
            name,
            ALWAYS_ON_HINT_NOTIFICATION_ID,
            NotificationCompat
                .Builder(context, SILENT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_tile_tunnel)
                .setContentTitle(context.getString(R.string.always_on_hint_title, name))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(settings)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build(),
        )
    }

    /** Always-on VPN could not bring [name] up, even after retrying. */
    fun alwaysOnFailed(name: String) {
        alert(
            name,
            context.getString(R.string.always_on_failed_text, name),
            title = context.getString(R.string.always_on_failed_title),
        )
    }

    /** Whether the screen is on, now and on every change. */
    private fun screenOn(): Flow<Boolean> =
        callbackFlow {
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) {
                        trySend(intent.action == Intent.ACTION_SCREEN_ON)
                    }
                }
            context.registerReceiver(
                receiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                },
            )
            trySend(power.isInteractive)
            awaitClose { context.unregisterReceiver(receiver) }
        }.distinctUntilChanged()

    private fun Throwable.reason(): String = message ?: context.getString(R.string.error_tunnel_state)

    private fun alert(
        name: String,
        text: String,
        title: String = context.getString(R.string.alert_title, name),
        id: Int = ALERT_NOTIFICATION_ID,
        channel: String = ALERTS_CHANNEL_ID,
    ) {
        val notification =
            NotificationCompat
                .Builder(context, channel)
                .setSmallIcon(R.drawable.ic_tile_tunnel)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openAppIntent())
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .build()
        // One alert of each kind per tunnel, replaced rather than stacked.
        manager.notify(name, id, notification)
    }

    private fun statusNotification(
        name: String,
        stats: TunnelStatistics?,
    ): Notification {
        val disconnect =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, NotificationActionReceiver::class.java)
                    .setAction(NotificationActionReceiver.ACTION_DISCONNECT)
                    .putExtra(NotificationActionReceiver.EXTRA_TUNNEL, name),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        // The lock screen only learns that a VPN is up, not which one.
        val public =
            NotificationCompat
                .Builder(context, STATUS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_tile_tunnel)
                .setContentTitle(context.getString(R.string.status_notification_public))
                .build()
        return NotificationCompat
            .Builder(context, STATUS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_tunnel)
            .setContentTitle(context.getString(R.string.status_notification_title, name))
            .setContentText(stats?.let { statisticsLine(context, it) })
            .setContentIntent(openAppIntent())
            .addAction(0, context.getString(R.string.status_notification_disconnect), disconnect)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setLocalOnly(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .build()
    }

    private fun openAppIntent(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val STATUS_CHANNEL_ID = "tunnel_status_channel"

        // Failures to connect: automation, always-on, missing VPN permission.
        const val ALERTS_CHANNEL_ID = "tunnel_alerts_channel"

        // A tunnel stopped by the system or another VPN app.
        const val DROPPED_CHANNEL_ID = "tunnel_dropped_channel"

        // A connected tunnel whose peer does not answer.
        const val SILENT_CHANNEL_ID = "tunnel_peer_silent_channel"
        private const val STATUS_NOTIFICATION_ID = 2002
        private const val ALERT_NOTIFICATION_ID = 2003

        // Apart from the other alerts, so that clearing it cannot clear one of those.
        private const val PEER_SILENT_NOTIFICATION_ID = 2004
        private const val ALWAYS_ON_HINT_NOTIFICATION_ID = 2005
        private const val STATUS_REFRESH_MILLIS = 2000L

        /** "↓ 1.2 MiB · ↑ 340 KiB · handshake 12 s ago", shared with the tunnel list. */
        fun statisticsLine(
            context: Context,
            stats: TunnelStatistics,
        ): String {
            val traffic =
                context.getString(
                    R.string.stats_traffic,
                    TrafficFormat.bytes(stats.rxBytes),
                    TrafficFormat.bytes(stats.txBytes),
                )
            val handshake =
                stats.handshakeAgeSeconds
                    ?.let { context.getString(R.string.stats_handshake, TrafficFormat.duration(it)) }
                    ?: context.getString(R.string.stats_no_handshake)
            return "$traffic · $handshake"
        }
    }
}
