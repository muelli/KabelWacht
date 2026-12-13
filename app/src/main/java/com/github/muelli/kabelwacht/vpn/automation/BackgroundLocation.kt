// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.vpn.automation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * The optional "Allow all the time" location grant (#90).
 *
 * After a reboot the monitor service is started from the background. Android 14
 * and newer refuse it the `location` foreground service type then unless the app
 * holds background location, and without that type the Wi-Fi name is redacted, so
 * a rule keyed on it cannot decide until the app is opened. This grant is the only
 * way around that. It is asked for only when a Wi-Fi rule needs a name, and it is
 * never used to read where the device is.
 */
object BackgroundLocation {

    /** Android 10 introduced the permission; the app's minimum is 29. */
    fun isSupported(sdkInt: Int): Boolean = sdkInt >= Build.VERSION_CODES.Q

    /**
     * Whether to offer the grant: the normal location grant must already be in
     * place (Android 11+ refuses to ask for both at once), and the background one
     * must still be missing.
     */
    fun shouldOffer(sdkInt: Int, hasFineLocation: Boolean, hasBackground: Boolean): Boolean =
        isSupported(sdkInt) && hasFineLocation && !hasBackground

    /**
     * Whether a tunnel's Wi-Fi name rule is at risk: it needs the name, and without
     * the background grant the name is hidden after a restart, so the rule cannot
     * decide until the app is opened. Shown as a warning, not only as a notice, since
     * leaving Location on "While using the app" looks finished but is not (#90).
     */
    fun ruleAtRisk(sdkInt: Int, usesWifiName: Boolean, hasBackground: Boolean): Boolean =
        usesWifiName && isSupported(sdkInt) && !hasBackground

    fun isGranted(context: Context): Boolean =
        !isSupported(Build.VERSION.SDK_INT) ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}
