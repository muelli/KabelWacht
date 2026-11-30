// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalNetworkStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun store() = LocalNetworkStore(folder.newFolder())

    @Test
    fun off_by_default() {
        assertFalse(store().isEnabled("home"))
    }

    @Test
    fun can_be_turned_on_and_off() {
        val store = store()
        store.set("home", true)
        assertTrue(store.isEnabled("home"))
        store.set("home", false)
        assertFalse(store.isEnabled("home"))
    }

    @Test
    fun rename_moves_the_setting() {
        val store = store()
        store.set("old", true)
        store.rename("old", "new")
        assertTrue(store.isEnabled("new"))
        assertFalse(store.isEnabled("old"))
    }

    @Test
    fun delete_forgets_the_setting() {
        val store = store()
        store.set("home", true)
        store.delete("home")
        assertFalse(store.isEnabled("home"))
    }
}
