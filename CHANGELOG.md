# Changelog

## 🌍 v0.19.0 — Open local sites without the VPN, and a Settings page

- **Sites that open without the VPN** — choose Iran, China and/or Russia in Settings; sites
  there then open directly and everything else keeps going through the VPN. The site lists are
  downloaded from GitHub the first time (Settings shows the progress), updated daily while
  connected, and can be updated by hand.
- **A Settings page** — per-app VPN, always-on VPN, language, theme, the log and About moved
  there, so the main page only has what you need to connect. If you're connected, Kite
  reconnects on its own when a change needs it.
- **Only critical errors are logged by default.** Turn off "Keep only critical logs" in
  Settings to log everything, e.g. to troubleshoot a server.
- Fixes connections over Hysteria2 and mKCP servers.

## 🐛 v0.18.2 — Steadier when the network drops

- Connections left over when the network drops are closed at once instead of lingering, and
  Kite reconnects cleanly when it comes back.
- The number of open connections is capped, so a misbehaving app can't use up the memory.
- SSH servers: a stuck handshake no longer blocks every other connection.
- A Telegram community link in About.

## 🪵 v0.18.1 — Small logs

- The log file is now emptied whenever it passes 1 MB, so a long session (a TV left on
  for days) can no longer fill the storage. It was already limited to warnings.
- The log viewer reads only the end of the file.
- New "Clear log" button in the log viewer, to free the space an old log already took.

## 🔳 v0.18.0 — QR codes for sharing

- **Show QR code** in the menu of every server and subscription, so another phone or TV can
  import it by scanning.

## 🐛 v0.17.2 — YouTube on Android TV, for real

- The VPN now carries IPv4 only. Android's Private DNS (on by default) bypassed Kite's
  IPv4-only DNS answers, so YouTube and Google apps kept trying IPv6, which most servers
  don't support, and failed to connect.

## 🐛 v0.17.1 — YouTube and other apps failing over IPv6

- Kite's DNS now answers with IPv4 addresses only. Most servers have no IPv6, so apps that
  prefer it (YouTube on Android TV, Google apps) couldn't connect even though the VPN and the
  connection test worked.

## 🗂️ v0.17.0 — XDrive and JSON configs

- **XDrive transport** — Kite's xray-core now includes XDrive (traffic relayed through a
  cloud drive such as Google Drive), taken from the newer upstream xray-core. Kite keeps the
  version that still accepts VLESS/Trojan without TLS.
- **Paste a JSON config** — an Xray JSON config can be pasted into the add box or imported
  from the clipboard. Outbounds using transports Kite doesn't edit itself, like XDrive, are
  kept exactly as given; both xray's own layout and the panel layout (`tuning`, `front`) work.

## 📱 v0.16.0 — Per-app VPN

- **Choose which apps use the VPN** (new apps button in the top bar): all apps, only the
  apps you pick, or all apps except the ones you pick. Applies from the next connection.

## 🐛 v0.15.2 — Crash fix: no more random disconnects

- Fixed Kite crashing (and so disconnecting) after minutes or hours, especially on Android
  TV while streaming. The cause was a bug in xray-core's UDP handling ("send on closed
  channel"), hit often once QUIC got blocked, as video apps retry it several times a second.
  Kite now ships xray-core with that bug fixed.

## 🔌 v0.15.1 — Lighter logging

- The connection log now only records warnings and errors. Before, every connection was
  written to it — with video apps retrying blocked QUIC several times a second, that grew to
  tens of megabytes over a few hours of streaming, a likely reason Android TV stopped Kite.

## 🔒 v0.15.0 — Stable build

- Same app as v0.13.5, now built with the exact Flutter and storage-package versions that
  v0.13.5 used. Newer versions had slipped into later builds and left the app on a blank
  screen on some Android TVs.

## ↩️ v0.14.0 — Back to v0.13.5

- Returns the app to exactly the v0.13.5 code, after later versions opened to a blank screen
  on some Android TVs. Installs as a normal update, so saved servers are kept.

## 🐛 v0.13.9 — Blank screen fix

- Fixed the app staying on a blank screen (seen on Android TV): the automatic restart added
  in v0.13.5 could get stuck restarting over and over. It is removed, and a connection that
  fails to start can no longer trigger any automatic restart.

## 🔍 v0.13.8 — Visible errors

- If part of the screen fails to draw, Kite now shows the error message there instead of a
  blank area, so it can be reported.

## 🐛 v0.13.7 — No more blank screen

- Fixed the app opening to a blank screen (seen on Android TV): starting or stopping the
  connection could block the thread that draws the app. That work now always runs in the
  background.

## 🔍 v0.13.6 — Send to TV diagnostics

- The TV's receive screen now shows how many requests reached it and lists all of the TV's
  network addresses, so another one can be tried if the QR code's address doesn't work.
- "Could not reach the TV" on the phone now includes the address and the exact error.

## 🔌 v0.13.5 — Reconnects after Android stops it

- When Android stops Kite's VPN service on its own (Android TV does this after a few
  hours), Kite now restarts itself a few seconds later and reconnects to the same server.
- If you open Kite after such a stop, it reconnects right away.

## 🎨 v0.13.4 — Smooth logo corners

- Redrew the logo's rounded corners as a clean, even shape.

## 🎨 v0.13.3 — Clean logo

- The Kite logo inside the app no longer has a black square behind its rounded corners.

## 🐛 v0.13.2 — No more drops after an hour

- Fixed the VPN dropping after an hour or so (most visible on Android TV, without any error
  message): memory slowly grew during long sessions until Android closed Kite. Connections
  that end on their own are now forgotten right away, and Kite's engine keeps its memory
  use in check.

## 🔌 v0.13.1 — Reconnects when Android takes the VPN away

- When the system takes the VPN away on its own (Android TV does this in the background
  after a while), Kite now reconnects to the same server instead of showing
  "Disconnected" — unless another VPN app took over.
- When a connection drops without you pressing disconnect, Kite shows why and when (e.g.
  "Android stopped Kite at 10:42; it reconnected"), to help track down such drops.

## 🔌 v0.13.0 — Stays connected

- **Survives network changes** — when Wi-Fi drops and comes back (or the phone switches
  between Wi-Fi and mobile data), Kite moves the VPN to the new network and drops the dead
  connections at once, so there's no need to disconnect and reconnect.
- **No more disconnects after a few hours** — if Android stops Kite in the background, it
  now restarts and reconnects to the same server. On first connect Kite also asks once to be
  excluded from battery optimization, which is what usually stops VPNs after a while.

## 📺 v0.12.2 — Connection panel fits the TV screen

- On Android TV the connection map and connect button are smaller, so the whole panel —
  including the connect button — fits on screen without scrolling.

## 💬 v0.12.1 — Provider support link

- When a subscription provides a support link (the standard `support-url` header), a small
  Telegram icon appears on the subscription — one tap opens the provider's support chat.
  Other support links show a support icon instead. Sync the subscription once to pick it up.

## 📋 v0.12.0 — Import from clipboard

- **Import from clipboard** — a new button in the top bar adds whatever share links or
  subscription URL you copied, in one tap.
- Removed site-name sniffing from the VPN again: blocking QUIC turned out to be the real
  fix for the wrong exit location.

## 🐛 v0.11.1 — QUIC goes over TCP

- In VPN mode, QUIC (HTTP/3 over UDP 443) is blocked, so browsers immediately use TCP.
  Many servers send UDP out of a different location than TCP, which made browsers show the
  wrong country even with the right server selected.

## ⚡ v0.11.0 — Right exit location, faster DNS

- **Fixed: apps exiting through the wrong country.** Traffic from the VPN reached the
  server as bare IP addresses, so servers that pick the exit location by site name sent it
  out of their default location (e.g. Germany instead of the selected Finland), even though
  Kite's own connection test showed the right country. Kite now reads the site name from
  each connection (sniffing) and sends that instead.
- **Faster DNS** — lookups are cached and share one encrypted DNS-over-HTTPS connection
  through the server, instead of every lookup opening its own connection.
- Local network addresses (Wi-Fi LAN, your carrier's internal DNS) now go direct instead
  of through the server.

## 🐛 v0.10.2 — Clean switch between servers

- Disconnecting or switching servers now closes every open connection immediately.
  Before, connections that were already open (e.g. a browser tab) kept going through the
  previous server for a few minutes, so sites still showed the old location.

## ⏱️ v0.10.1 — Connection timer

- While connected, a timer under "Connected" shows how long you've been connected to the
  current server; it keeps counting if you close and reopen the app, and restarts when you
  switch servers.

## ⚙️ v0.10.0 — Mux, fragment and startup sync

- **Mux** — multiplex many connections over one, with adjustable concurrency.
- **Fragment** — split the TLS ClientHello (or the first packets) into small, delayed
  pieces to get past SNI-based filtering; packets, length and interval are adjustable.
  Both are set per server in the editor.
- **Update subscriptions on startup** — every subscription refreshes when Kite opens. On by
  default; toggle it in the ⋮ menu next to Ping.

## 🗺️ v0.9.3 — Map fix for countries at the edge

- The info card on the connection map moves to the left when the country is on the right
  (Australia, Japan, New Zealand…), so it no longer hides the highlighted country.
- Tall countries are zoomed in closer.

## 🔀 v0.9.2 — Switch servers in one tap

- Tapping another server while connected switches the connection to it right away.

## 🐛 v0.9.1 — Map visible on Android TV

- After a connection test the map scrolls into view, and it can be reached with the remote,
  so it's no longer hidden below the bottom of the TV screen.

## 🗺️ v0.9.0 — Connection map

- **Test connection** now shows a map zoomed onto the country your traffic exits from, with
  that country highlighted, next to a card with its flag, name (in your language), your IP
  and the delay. The map is built in (Natural Earth, public domain), so it works offline.

## 🧩 v0.8.0 — More transports and ECH

- **New transports**: mKCP (header type and seed), HTTPUpgrade, XHTTP (mode and advanced
  JSON options) and h2 (carried over XHTTP's HTTP/2 stream mode, since xray-core no longer
  ships the plain HTTP/2 transport). gRPC gains multi mode and authority.
- **ECH** (Encrypted Client Hello) for TLS and Hysteria2 servers — hides the real site name
  from network filters.
- Links and Clash, sing-box and Xray subscriptions using these options import correctly,
  and all of them can be set in the server editor.

## 🐛 v0.7.1 — SSH default port

- A new SSH server added manually starts on port 22.

## 🔐 v0.7.0 — SSH servers

- **SSH** — use any SSH server as a proxy: password or private key (with optional
  passphrase), and optional host-key verification. Works in VPN and proxy mode; DNS is
  resolved over TCP through the tunnel.
- `ssh://user:password@host:port#name` links import (also from QR codes) and share; SSH
  servers can be added manually and edited.
- SSH carries TCP only — apps that try UDP (e.g. QUIC) fall back to TCP automatically.

## 🚀 v0.6.0 — Hysteria2 support

- **Hysteria2** — `hysteria2://` and `hy2://` links (and Hysteria2 entries in Clash, sing-box
  and Xray subscriptions) now import and connect, with Salamander obfuscation, port hopping,
  custom SNI and certificate pinning. Scan them from a QR code too.
- The server editor supports Hysteria2, and it can be added manually.
- Pinging a Hysteria2 server always measures real delay, since it runs over UDP (QUIC).

## 📺 v0.5.3 — Clearer focus on Android TV

- The control selected with the remote is now clearly highlighted with a strong tint and a
  bright outline, so it's easy to see where you are on the TV.
- The connect button is back to the Kite blue while connected.

## 🟢 v0.5.2 — Green connect button

- The connect button turns a soft green with a gentle glow while connected.

## 🎨 v0.5.1 — New app icon and TV banner

- Sharper, full-size app icon that fills the launcher shape on every phone.
- New Android TV home-screen banner with the Kite logo and name.

## 📺 v0.5.0 — Send configs from phone to TV

- **Send to TV** — on Android TV, tap the new QR button to show a code. On your phone,
  choose **Send to TV** from any server or subscription menu and scan it: the config
  arrives on the TV over your local Wi-Fi, no typing needed. Scanning the code with a
  normal camera app opens a small page where links can be pasted too.
- **More accurate TCP / HTTP ping** — the server's hostname is resolved before timing,
  and TCP ping takes the best of two handshakes, so values match the real network path.
- Fixed the connection log sometimes filling with binary data after reconnecting in VPN
  mode.

## 🔤 v0.4.2 — Vazirmatn font for Persian

- Persian now uses the **Vazirmatn** font across the whole app for clearer, more natural text.

## 🐛 v0.4.1 — Subscription list fix and tidier ping bar

- Fixed subscriptions showing **0 servers**: with sorting off, the list shown under a
  subscription was emptied on screen (the servers themselves were never lost).
- The ping bar fits on phones: TCP / HTTP / Real delay on one line, with compact Ping and
  menu buttons.
- Slightly more compact connect button, so more of the server list fits on screen.

## ✨ v0.4.0 — Edit servers and add them manually

- **Server editor** — "Edit" in a server's menu opens a full-screen editor: name, address,
  port; UUID / password / method depending on the protocol, VLESS flow and encryption, VMess
  cipher; transport (TCP with optional HTTP header, WebSocket, gRPC) with host, path and
  service name; security (none, TLS, REALITY) with SNI, fingerprint, ALPN, public key,
  short ID and spiderX.
- **Add manually** — the add dialog can create a new VLESS, VMess, Trojan or Shadowsocks
  server from scratch in the same editor.

## 🐛 v0.3.1 — Accurate real delay and connection test

**Real delay** and **Test connection** reported several hundred ms too much: they timed the
very first request through the server, which is mostly one-off setup (TCP plus the TLS /
REALITY handshakes). Both now send a warm-up request first and report the second one over
the already-open connection, comparable with other V2Ray clients.

## ✨ v0.3.0 — Ping: sort by delay, remove failed servers, test one subscription

- **Sort by delay** — fastest servers first, failed ones last (in the **⋮** menu next to Ping).
- **Remove failed servers** — deletes every server that failed the last test, after asking.
- **Test one subscription** — ping just that group instead of everything.
- **Stop** — cancel a test that's running.
- **Results are remembered** — delays stay visible after restarting, until the next test.
- **Clear results** from the same menu.
- Subscription rows keep **sync** visible and move share/edit/delete/test into a **⋮** menu,
  so long subscription names fit on phones.
- **Update download progress** — in-app updates show a progress bar, the percentage and
  the MB downloaded, until Android's installer opens.

## ✨ v0.2.0 — Kite icon and ping modes

- **New app icon** — the Kite logo, as an adaptive icon that fits every launcher shape.
- **Ping: TCP · HTTP · Real delay** — a switch and a Ping button above the server list, same
  as desktop:
  - **TCP** — time to open a connection to the server's port (fastest; only proves it's
    reachable).
  - **HTTP** — time until the server answers a plain HTTP request.
  - **Real delay** — a real request through the server via a temporary xray-core connection;
    the only mode that proves the server really works.

## ✨ v0.1.3 — Scan QR codes

- The **+** dialog has a **Scan QR** button: point the camera at a server or subscription
  QR code and it's added directly. Works offline, without Google Play services. Hidden on
  TVs; the camera is optional, so the app still installs on devices without one.

## 🐛 v0.1.2 — VLESS encryption fix, for real this time

v0.1.1 was accidentally built with the previous version of the shared desktop code (the Go
module proxy returned a cached commit), so it didn't include the VLESS encryption fix. The
core is now pinned to an exact desktop release (v0.12.2) so every build uses known code.

## 🐛 v0.1.1 — Support VLESS post-quantum encryption

- Servers using xray-core's new VLESS encryption (`encryption=mlkem768x25519plus...`)
  connected but passed no traffic (the connection test failed with `EOF`): Kite always sent
  `encryption: none`. The link's value is now used.
- Log screen: **Errors only** view (opens by default when there are errors) and a **Copy**
  button, so the log can be shared easily.

## 🎉 v0.1.0 — First Android & Android TV release

- One universal APK for every phone, tablet and Android TV (ARM 32/64-bit, x86/x86_64).
- Same core as the desktop app: `vmess://`, `vless://`, `trojan://`, `ss://` links and
  subscriptions (base64 lists, Clash/Mihomo YAML, sing-box/Xray JSON, SIP008), with xray-core.
- **VPN mode** (all apps, through Android's VpnService) or **Proxy only** (local HTTP/SOCKS).
- Subscription groups with sync, share, edit, delete, usage/expiry and auto-sync.
- Share, rename and delete servers; ping all servers.
- Connection test (exit IP, country, delay), live and total traffic, xray log viewer.
- Persistent notification with a Disconnect button.
- Kill switch via Android's "Always-on VPN" + "Block connections without VPN".
- In-app updates from GitHub Releases.
- 8 languages, dark/light theme, full TV remote (D-pad) navigation.
