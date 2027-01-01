package kitecore

import (
	"bytes"
	"encoding/json"
	"path/filepath"
	"runtime"
	"testing"

	"github.com/xtls/xray-core/core"
	"github.com/xtls/xray-core/infra/conf/serial"

	"github.com/freeb5d/kite/pkg/profile"
	"github.com/freeb5d/kite/pkg/xrayconf"
)

// TestDirectCountries downloads the real lists and checks that the bundled
// xray-core accepts them in both modes, within a TV's memory.
func TestDirectCountries(t *testing.T) {
	dir := t.TempDir()
	if GeoUpdated(dir, "ir") != 0 {
		t.Fatal("lists reported before any download")
	}
	if err := UpdateGeo(dir, "ir,cn,ru"); err != nil {
		t.Fatal(err)
	}
	at := GeoUpdated(dir, "ir,cn,ru")
	if at == 0 {
		t.Fatal("lists missing after the download")
	}
	if err := RefreshGeo(dir, "ir,cn,ru"); err != nil || GeoUpdated(dir, "ir,cn,ru") != at {
		t.Fatalf("fresh lists were downloaded again (err %v)", err)
	}

	server := profile.Server{Protocol: "trojan", Address: "192.0.2.1", Port: 443, Password: "pw", Extra: map[string]string{"security": "tls"}}
	options, _ := json.Marshal(startOptions{GeoDir: dir, DirectCountries: []string{"ir", "cn", "ru"}, LocalDNS: []string{"192.168.1.1"}})
	log := filepath.Join(t.TempDir(), "xray.log")

	// VPN mode, without the tunnel itself.
	o, err := buildOptions(string(options), true, log)
	if err != nil {
		t.Fatal(err)
	}
	if o.LogLevel != "error" || len(o.GeoCountries) != 3 {
		t.Fatalf("unexpected options: %+v", o)
	}
	raw, err := xrayconf.Build(server, o)
	if err != nil {
		t.Fatal(err)
	}
	config, err := serial.LoadJSONConfig(bytes.NewReader(raw))
	if err != nil {
		t.Fatal(err)
	}
	config.Inbound = nil
	inst, err := core.New(config)
	if err != nil {
		t.Fatal(err)
	}
	config = nil
	runtime.GC()
	var m runtime.MemStats
	runtime.ReadMemStats(&m)
	t.Logf("heap with all three countries: %d MB", m.HeapAlloc>>20)
	if m.HeapAlloc > 100<<20 {
		t.Error("too much memory for a TV")
	}
	inst.Close()

	// Proxy mode, for real.
	s, _ := json.Marshal(server)
	if err := Start(string(s), -1, log, string(options)); err != nil {
		t.Fatal(err)
	}
	if err := Stop(); err != nil {
		t.Fatal(err)
	}
}
