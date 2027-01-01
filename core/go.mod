module github.com/freeb5d/kite-android/core

go 1.27

// Shared link parser and xray config builder. Pinned to an exact desktop
// commit: "@main" can resolve to a stale commit through the Go module proxy.
require github.com/freeb5d/kite v0.29.1-0.20270101183244-ab8467f33066

// v1.260327.0 with a crash fix in its TUN UDP handler (see udp_fullcone.go).
// Newer upstream releases have the fix but reject VLESS/Trojan without TLS.
replace github.com/xtls/xray-core => ./third_party/xray-core
