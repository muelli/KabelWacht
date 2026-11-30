// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht.data

import android.content.Context
import java.io.File

/**
 * Remembers which tunnels let the local network bypass them.
 *
 * One empty marker file per tunnel under `filesDir/local-network/<name>`: off is the
 * default and costs nothing on disk, and the wg-quick `.conf` files stay untouched
 * (they are strictly parsed and exportable).
 */
class LocalNetworkStore(private val dir: File) {

    constructor(context: Context) : this(File(context.filesDir, DIR))

    init {
        dir.mkdirs()
    }

    fun isEnabled(name: String): Boolean = fileFor(name).exists()

    fun set(name: String, enabled: Boolean) {
        val file = fileFor(name)
        if (enabled) file.createNewFile() else file.delete()
    }

    fun delete(name: String) {
        fileFor(name).delete()
    }

    fun rename(oldName: String, newName: String) {
        if (oldName == newName) return
        val old = fileFor(oldName)
        if (old.exists()) old.renameTo(fileFor(newName))
    }

    private fun fileFor(name: String) = File(dir, name)

    private companion object {
        const val DIR = "local-network"
    }
}
