package kitecore

import (
	"fmt"
	"strings"

	"github.com/freeb5d/kite/pkg/geo"
)

// The site lists of the countries opened without the VPN live in dir.
// countries is a comma-separated list: "ir", "cn", "ru".

func splitList(s string) []string {
	return strings.FieldsFunc(s, func(r rune) bool { return r == ',' })
}

// GeoUpdated returns when the lists were last downloaded (unix ms, the
// oldest one), 0 if any is missing.
func GeoUpdated(dir, countries string) int64 {
	var oldest int64
	for _, c := range splitList(countries) {
		at := geo.Updated(dir, c)
		if at.IsZero() {
			return 0
		}
		if ms := at.UnixMilli(); oldest == 0 || ms < oldest {
			oldest = ms
		}
	}
	return oldest
}

// UpdateGeo downloads the newest lists, through the tunnel while connected.
func UpdateGeo(dir, countries string) error {
	return updateGeo(dir, splitList(countries))
}

// RefreshGeo downloads those lists that are missing or over a day old.
func RefreshGeo(dir, countries string) error {
	return updateGeo(dir, geo.Stale(dir, splitList(countries)))
}

func updateGeo(dir string, countries []string) error {
	if len(countries) == 0 {
		return nil
	}
	proxy := ""
	if IsRunning() {
		proxy = fmt.Sprintf("127.0.0.1:%d", HTTPPort)
	}
	return geo.Update(dir, countries, proxy)
}
