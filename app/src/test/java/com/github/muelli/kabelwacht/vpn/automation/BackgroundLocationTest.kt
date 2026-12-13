// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.vpn.automation

import com.github.muelli.kabelwacht.data.TunnelRunConditions
import com.github.muelli.kabelwacht.data.WifiConditionMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundLocationTest {

    @Test
    fun offered_once_normal_location_is_granted_and_background_is_missing() {
        assertTrue(BackgroundLocation.shouldOffer(sdkInt = 34, hasFineLocation = true, hasBackground = false))
    }

    @Test
    fun not_offered_before_the_normal_location_grant() {
        // Android 11+ refuses to ask for both at once.
        assertFalse(BackgroundLocation.shouldOffer(sdkInt = 34, hasFineLocation = false, hasBackground = false))
    }

    @Test
    fun not_offered_when_already_granted() {
        assertFalse(BackgroundLocation.shouldOffer(sdkInt = 34, hasFineLocation = true, hasBackground = true))
    }

    @Test
    fun rule_is_at_risk_when_it_needs_the_name_and_background_is_missing() {
        // Location left on "While using the app" is exactly this case (#90).
        assertTrue(BackgroundLocation.ruleAtRisk(sdkInt = 34, usesWifiName = true, hasBackground = false))
    }

    @Test
    fun rule_is_not_at_risk_without_a_name_rule_or_with_the_grant() {
        assertFalse(BackgroundLocation.ruleAtRisk(sdkInt = 34, usesWifiName = false, hasBackground = false))
        assertFalse(BackgroundLocation.ruleAtRisk(sdkInt = 34, usesWifiName = true, hasBackground = true))
    }

    @Test
    fun uses_wifi_name_only_for_enabled_list_rules() {
        val base = TunnelRunConditions(enabled = true, wifiEnabled = true)
        assertFalse(base.copy(wifiMode = WifiConditionMode.ANY).usesWifiName)
        assertTrue(base.copy(wifiMode = WifiConditionMode.EXCLUDE_LIST).usesWifiName)
        assertTrue(base.copy(wifiMode = WifiConditionMode.INCLUDE_LIST).usesWifiName)
        assertFalse(base.copy(wifiMode = WifiConditionMode.EXCLUDE_LIST, enabled = false).usesWifiName)
        assertFalse(base.copy(wifiMode = WifiConditionMode.EXCLUDE_LIST, wifiEnabled = false).usesWifiName)
    }

    @Test
    fun supported_from_android_10() {
        assertTrue(BackgroundLocation.isSupported(29))
        assertFalse(BackgroundLocation.isSupported(28))
    }
}
