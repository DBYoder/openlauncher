# Offline time zone map

`app/src/main/assets/tz_grid.bin` tells the launcher which time zone a GPS position is in, with no internet.
"Time Zone From GPS" in Settings uses it to keep the launcher's clocks right whatever zone the head unit is set to.

It is a world grid of 0.02° cells (about 2 km), each holding a zone id, stored as run-length encoded rows (~590 KB).
The format is described at the top of `build_tz_grid.py`; the reader is `util/TimeZoneGrid.kt`.

## Data and licence

Built from [timezone-boundary-builder](https://github.com/evansiroky/timezone-boundary-builder)
(`timezones-now.geojson.zip`, release 2026f). That data comes from OpenStreetMap and is under the
[Open Database License (ODbL)](https://opendatacommons.org/licenses/odbl/): © OpenStreetMap contributors.
The grid in this repository is a derived database under the same licence.

The "now" variant merges zones that keep the same clock from now on (Indianapolis is stored as New_York,
Regina as Mexico_City), so the map has about 60 zones. The clock is still right; the zone's name may be a
neighbour's.

## Updating

When zones change (a country drops daylight saving, a county moves), rebuild from the newest release:

```bash
pip install pillow
curl -LO https://github.com/evansiroky/timezone-boundary-builder/releases/latest/download/timezones-now.geojson.zip
unzip timezones-now.geojson.zip
python3 tools/tzdata/build_tz_grid.py combined-now.json app/src/main/assets/tz_grid.bin
```

Then run the unit tests (`TimeZoneGridTest`) and update the release named above.
