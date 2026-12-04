// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.vpn.automation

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
    fun supported_from_android_10() {
        assertTrue(BackgroundLocation.isSupported(29))
        assertFalse(BackgroundLocation.isSupported(28))
    }
}
