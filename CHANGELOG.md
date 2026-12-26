# Changelog

All notable changes to KabelWacht are documented here. The format is based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Per-release notes shown
in F-Droid live in `fastlane/metadata/android/en-US/changelogs/`.

## [Unreleased]

### Added
- A tunnel that **stops getting through is restarted once** (#103). This does not
  repeat until a handshake has succeeded. Without "Block connections without
  VPN", traffic can leave outside the tunnel during that brief restart. If the
  restart helps and always-on VPN is off, a notification points that setting out.

## [236] — versionCode 236

### Changed
- The **"Allow all the time" step for Wi-Fi names is harder to miss**. The notice
  on the run conditions screen is now a warning and says that "Allow only while
  using the app" is not enough. A tunnel with a Wi-Fi name rule also shows "Wi-Fi
  rule may not work after a restart" on its row in the list, until the grant is
  made. Both go away once Location is set to "Allow all the time" (#90).

## [225] — versionCode 225

### Added
- **Wi-Fi name rules can work right after a restart.** On Android 14 and newer
  the monitor, started at boot, was refused the location service type, so the
  Wi-Fi name stayed hidden and a rule on it (for example "not on my home Wi-Fi")
  could not decide until the app was opened (#90). The Wi-Fi rules section now
  offers an optional "Allow all the time" step for Location once the normal
  Location permission is granted. It is never asked for otherwise, and your
  position is still never read or stored.

### Fixed
- The **"peer does not answer" alert no longer fires on a tunnel that was
  simply used and then left alone**. Without a persistent keepalive, the
  handshake of an idle tunnel ages, and the alert took the traffic of the
  finished session for unanswered sending, so it came back a minute or two
  after every use and went away when the tunnel was used again. It now needs
  something sent that nothing answered, which only a silent peer causes.
  Hostname-endpoint recovery shares the check, so it no longer looks the name
  up for nothing either.

## [220] — versionCode 220

### Added
- **Keep the local network reachable** while a tunnel sends everything through
  the VPN. A per-tunnel switch on the edit screen (off by default) lets traffic
  to private addresses (`10/8`, `172.16/12`, `192.168/16`, `169.254/16`,
  `fc00::/7`, `fe80::/10`) skip the tunnel, so a server or printer on the LAN
  works without switching the VPN off. It only applies to a tunnel with a
  `0.0.0.0/0` or `::/0` route, needs Android 13 or newer, and does not get
  around Android's lockdown. That blocks it as well.
- **Meta+/ shows the keyboard shortcuts** (search, new tunnel, delete, save) in
  Android's shortcuts overlay.
- **Ctrl+1 to Ctrl+9 switch the first nine tunnels** of the list on or off, the
  same as their switch.
- The run conditions screen **warns when Android's lockdown is on** ("Block
  connections without VPN"). With lockdown, a network that the conditions
  exclude does not get normal internet: Android blocks all traffic of every app
  while no VPN is up, and the app cannot change that. Android only tells while a
  tunnel is connected, so the notice goes by what was seen the last time one
  connected.

### Changed
- In desktop mode a new window opens at a natural size (560 by 760 dp) instead
  of a large default that left the content in a narrow, heavily padded column.
  Resizing the window no longer restarts the screen.
- Built against Android API 37.1 (required by Compose 1.13), with AGP 9.5.3,
  Gradle 9.9.2 and Robolectric 4.18.1. Nothing changes for users; the minimum
  Android version stays 10.

## [187] — versionCode 187

### Added
- An **alert when a tunnel is connected but its peer does not answer**. Android
  and WireGuard count a tunnel as up as soon as its interface exists, so a
  blocked or dead peer left the toggle on and the key symbol showing, and with
  lockdown nothing got through, without any sign of a problem. A tunnel that
  sends without being answered for a minute now raises an alert, which goes
  away by itself when the peer answers or the tunnel is switched off. It works
  for any endpoint, not just hostnames.

### Fixed
- A tunnel whose endpoint is a hostname (dynamic DNS) **recovers when the peer's
  address changes**. The name is looked up once, when the tunnel comes up; if
  the peer moved afterwards, or the record still held the old address at that
  moment, the tunnel stayed up without ever connecting until it was switched
  off and on by hand. Now a tunnel that sends without being answered has its
  hostname looked up again, over the physical network, and is reconnected when
  the address has changed. A peer that is merely down is looked up less and
  less often, but never restarts the tunnel. Switching a tunnel on also looks
  the name up afresh each time, where before it could reuse an answer of the
  last couple of minutes.

### Changed
- The alerts are split over **three notification channels** — "Connection
  problems" (failed automatic or always-on connections, missing VPN permission),
  "Tunnel stopped" and "Peer not answering" — so that Android's own settings can
  give each its own sound, pop-up behaviour, or silence. Tunnel-stopped alerts
  were on "Connection problems" before, and now start with the default
  settings of their new channel.
- The overflow menu of the tunnel list, whose only entry was a link to the
  privacy policy, is gone. The policy is still in the repository and the store
  listing.

## [174] — versionCode 174

### Added
- While a tunnel is connected, a **status notification** puts the app's icon in
  the status bar and shows the live traffic and the last handshake, with a
  Disconnect action. The lock screen only shows "VPN connected".
- **Traffic statistics**: the connected tunnel's row shows bytes received and
  sent, and how long ago the last handshake was — or that there was none yet,
  the tell-tale of a wrong key or an unreachable endpoint.
- **Alerts** when a tunnel could not connect without anyone watching: run
  conditions that failed to connect (or lack VPN permission), always-on VPN
  failing, or the tunnel being stopped by the system or another VPN app.

### Fixed
- Notification permission is now requested (on the first connect, Android 13+);
  until now no notification of the app could show there.
- Run-condition monitoring could stop the moment it started. The flow reporting
  whether any tunnel has rules enabled was seeded with "none" and corrected only
  afterwards on a background dispatcher, so whoever read it first could act on
  the placeholder: the monitor service would stop itself, or the app would stop
  the service it was about to need. It is now seeded from the stored rules,
  which are read from disk synchronously.

### Changed
- The app is compiled against Android 17 (API 37), which current AndroidX and
  Compose releases require. The target SDK stays at 36, so runtime behaviour
  does not change.
- Build toolchain and dependencies updated: Android Gradle plugin 9.5.1,
  Kotlin 2.4.21, Compose BOM 2026.09.00, and newer AndroidX core, navigation,
  DataStore, annotation and collection libraries.

## [142] — versionCode 142

### Added
- Long-pressing the **Quick Settings tile** opens the app, instead of the
  system's app-info page ([#49](https://github.com/muelli/KabelWacht/issues/49)).

### Fixed
- Renaming a tunnel keeps it as the **always-on** tunnel; the setting used to
  keep the old name, so always-on did nothing when several tunnels existed
  ([#48](https://github.com/muelli/KabelWacht/issues/48)).
- A profile whose configuration cannot be parsed is **listed as invalid**, with
  a delete action. It used to be hidden while its file still occupied the name
  ([#48](https://github.com/muelli/KabelWacht/issues/48)).

## [135] — versionCode 135

### Added
- The edit screen shows the tunnel's **public key**, derived live from the
  private key, with a button to copy it for the peer's admin. The tunnel menu
  also offers "Copy public key" (#33).
- Each home-screen widget can be bound to a **specific tunnel**: the launcher
  asks when the widget is placed, and Android 12+ can reconfigure it later.
  "Automatic" keeps the previous behaviour (follow the connected tunnel, else
  the one used last), so existing widgets are unaffected.
- The widget **resizes in both directions** and adapts: just the icon when
  small, name and state in a row at the default size, and a larger stacked
  layout when tall. A connected tunnel tints the widget background.
- On Android 13+ KabelWacht **asks for notification permission** when you turn
  on run conditions and once after you first connect a tunnel; until then
  Android silently hid the automation notification and the always-on failure
  warning. Declining is fine: everything keeps working, and the run conditions
  screen shows a notice with a way to grant it later.

### Fixed
- Renaming a tunnel follows through to the widgets bound to it instead of
  orphaning them; a widget whose tunnel was deleted says so and offers to
  pick another instead of quietly toggling a different one.
- A tunnel switched on by hand **stays on** even where its run conditions say
  otherwise, until the network changes; previously automation took it down
  again within a second.
- When several tunnels' run conditions match, the choice is **predictable**:
  a connected tunnel that still qualifies stays, otherwise the first in the
  list connects. It used to depend on the order of files on disk.
- The run conditions screen **warns when other tunnels compete** for the same
  networks.
- With run conditions set up and location granted, the app **no longer
  crashes after a restart** on Android 14 and later. Monitoring now starts
  without the location service type in the background and picks it up when
  the app is next opened; until then Wi-Fi rules see an unknown network.
  ([#34](https://github.com/muelli/KabelWacht/issues/34))
- **Always-on VPN connects after a restart** even when no network is up yet:
  instead of giving up silently when the endpoint cannot be resolved, it
  tries again once a network appears, and posts a notification if it still
  cannot connect. ([#34](https://github.com/muelli/KabelWacht/issues/34))

## [117] — versionCode 117

### Fixed
- The app bundle is signed with an RSA key, which is the only kind Google
  Play accepts; it rejected the previous EC-signed bundle as having an
  invalid signature. The key is derived from the existing seed like the
  others, and is only Play's upload key — nothing about the APKs this
  project distributes changes.

## [112] — versionCode 112

### Added
- Hardware-keyboard shortcuts: Ctrl+F searches (Esc closes it), Ctrl+N creates
  a tunnel, Delete on a focused row asks to delete it, and Ctrl+S saves in the
  editor. The whole app is keyboard-navigable: every control is reachable and
  operable with Tab/arrow keys and Enter/Space.

## [99] — versionCode 99

### Fixed
- Wi-Fi SSID rules keep working while monitoring in the background. Even with
  location permission granted, Android 12+ redacts the network name from the
  callback unless it opts in, and the older lookup is background-restricted —
  so "all Wi-Fis except home" could leave the tunnel up at home. The callback
  now opts in, and the monitor service takes the `location` foreground type
  while (and only while) the permission is actually granted.

### Changed
- CI installs the Android SDK without the obsolete `tools` package, which
  Google removed and which broke every build; the SDK setup action is updated
  to 4.0.4.

## [96] — versionCode 96

### Added
- Search in the tunnel list (shown from four tunnels up): matches the tunnel
  name first, then endpoints, DNS, addresses and allowed IPs — never key
  material.
- **Run conditions**: tunnels can connect and disconnect automatically based
  on the current network — only on Wi-Fi, all Wi-Fis except chosen networks,
  only specific Wi-Fis, never (or only) on mobile data or roaming, Ethernet
  on/off, unmetered networks only. Reading Wi-Fi names requires Android's
  location permission, which is requested only if SSID rules are used; GPS is
  never touched. A lightweight foreground service watches for network changes
  only while at least one tunnel has conditions enabled.
- **Launcher shortcuts** (long-press the app icon), a **home-screen widget**
  and a **Quick Settings tile** to toggle a tunnel with one tap. Widget and
  tile show the active tunnel — or the most recently used one — and its
  state; on a locked device the tile toggles only after unlocking.
- **Search** in the tunnel list (shown from four tunnels up): matches the
  tunnel name first, then endpoints, DNS, addresses and allowed IPs — never
  key material.

### Changed
- Better desktop-mode and large-screen support: the app now targets Android 16
  (API 36), declares itself freely resizable for desktop windowing, and its
  screens stay a readable centered pane instead of stretching across wide
  windows.

### Fixed
- Location is requested as coarse *and* fine together, as Android 12+
  requires; a fine-only request was silently denied there, leaving Wi-Fi SSID
  rules unable to read network names.

## [81] — versionCode 81

### Fixed
- Release APKs are signed with `--alignment-preserved` so F-Droid's
  reproducible-build verification can match them, and the repository landing
  page no longer emits an invalid `fdroidrepos:` link.

## [77] — versionCode 77

### Added
- All user-visible strings are now translatable resources; `CONTRIBUTING.md`
  explains how to contribute a language.
- New tunnels (blank or imported) are prefilled with a free auto-generated
  name (`wg-tunnel-1`, `wg-tunnel-2`, …).
- Continuous release-candidate builds: every push to `main` is published to
  the project's own F-Droid repository as an `-rc` version, which clients do
  not auto-update to.
- A little easter egg in the tunnel list.

### Changed
- Importing a configuration (QR or file) that exactly matches a stored tunnel
  now says so instead of offering a second import.

## [6] — versionCode 6

### Added
- The tunnel editor now shows structured **Interface** and **Peer** sections
  (typed fields, masked keys, add/remove peers, one-tap key generation); the
  full wg-quick text remains available in a collapsed "Raw configuration"
  expander, kept in two-way sync.
- Export a tunnel to a standard wg-quick `.conf` file, gated by device
  authentication (the file contains the private key), with guidance that
  enrolling another device freshly beats transferring credentials.
- Phone screenshots in the F-Droid listing (and, small, on the repository's
  landing page).

### Fixed
- The editor title no longer stays "New tunnel" when editing an existing one.

## [5] — versionCode 5

### Changed
- **Signing keys rotated**: both the APK signing key and the repository index
  key are now EC P-256 identities derived from single seed secrets
  (`scripts/derive-signing-key.py`); public certificates are pinned in
  `signing/`. One-time: uninstall the old app, remove and re-add the
  repository (new fingerprint), reinstall.

## [4] — versionCode 4

### Changed
- Build toolchain upgraded to AGP 9.2.0 / Gradle 9.6.1 (built-in Kotlin);
  reproducibility re-verified. Repository icon added to the F-Droid repo entry.
  No functional changes.

## [3] — versionCode 3

### Added
- **Always-on VPN** support: Android can now (re)connect the most recently used
  tunnel automatically via the system always-on VPN feature, including after a
  reboot. A shield action opens the system VPN settings.
- App icon and full description in the F-Droid repository listing (editable icon
  source lives in `artwork/icon.svg`).
- Predictive back gesture.
- REUSE compliance, `SECURITY.md`, Gradle dependency verification, community-health
  docs, a privacy policy, and CI supply-chain hardening (SHA-pinned actions,
  Dependabot).

### Changed
- Kotlin updated to 2.4.10; CI made faster and lighter (single-ABI PR builds,
  Gradle configuration cache).

## [2] — versionCode 2

### Changed
- Relicensed to **AGPL-3.0-or-later**.
- WireGuard is now built **entirely from source** (wireguard-go + wireguard-tools)
  instead of a prebuilt library.
- The release build is **byte-for-byte reproducible**, enforced in CI.

## [1] — versionCode 1

### Added
- Initial release: create, list, edit and delete WireGuard tunnel profiles.
- Import configurations by QR code or `.conf` file.
- Connect/disconnect with a per-tunnel switch (userspace backend, no root).
