// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors

package com.github.muelli.kabelwacht

import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.github.muelli.kabelwacht.ui.nav.KabelWachtNavHost
import com.github.muelli.kabelwacht.ui.theme.KabelWachtTheme
import com.github.muelli.kabelwacht.vpn.automation.ConditionMonitorService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            KabelWachtTheme {
                KabelWachtNavHost()
            }
        }
    }

    /**
     * Feeds Android's keyboard-shortcuts overlay (Meta+/ on a desktop-mode or
     * hardware-keyboard device). The shortcuts themselves are handled in the
     * screens; this only tells the system about them.
     */
    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>,
        menu: Menu?,
        deviceId: Int,
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data += KeyboardShortcutGroup(
            getString(R.string.shortcuts_group_tunnels),
            listOf(
                KeyboardShortcutInfo(getString(R.string.shortcut_search), KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo(getString(R.string.shortcut_close_search), KeyEvent.KEYCODE_ESCAPE, 0),
                KeyboardShortcutInfo(getString(R.string.shortcut_new_tunnel), KeyEvent.KEYCODE_N, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo(getString(R.string.shortcut_delete_tunnel), KeyEvent.KEYCODE_FORWARD_DEL, 0),
            ) + (1..9).map { n ->
                KeyboardShortcutInfo(
                    getString(R.string.shortcut_toggle_tunnel, n),
                    KeyEvent.KEYCODE_0 + n,
                    KeyEvent.META_CTRL_ON,
                )
            },
        )
        data += KeyboardShortcutGroup(
            getString(R.string.shortcuts_group_editor),
            listOf(
                KeyboardShortcutInfo(getString(R.string.shortcut_save), KeyEvent.KEYCODE_S, KeyEvent.META_CTRL_ON),
            ),
        )
    }

    override fun onStart() {
        super.onStart()
        // Now in the foreground, the monitor may take the location service type
        // it could not get when started at boot.
        ConditionMonitorService.reassert(this)
    }
}
