#!/usr/bin/env python3
"""Builds app/src/main/assets/tz_grid.bin: which time zone each ~2 km cell of the world is in, for the offline
time zone lookup (com.openlauncher.app.util.TimeZoneGrid).

Input: combined-now.json from timezone-boundary-builder's timezones-now.geojson.zip
(https://github.com/evansiroky/timezone-boundary-builder/releases; data under ODbL, from OpenStreetMap).
"now" merges zones that keep the same clock from now on, so it has about 60 zones.

    pip install pillow
    python3 build_tz_grid.py combined-now.json ../../app/src/main/assets/tz_grid.bin

Format (all integers big-endian unless "varint", which is unsigned LEB128):
    "TZG1"
    int32 width, int32 height       cells; cell (0, 0) is the north-west corner at lon -180, lat 90
    int32 cellMicroDeg              cell size in millionths of a degree
    int16 zoneCount, then zoneCount x (int8 length, UTF-8 zone id); zone 0 is "" (no zone: sea)
    int32 x height                  byte offset of each row, from the start of the row data
    row data: per row, varint runCount, then runCount x (varint zone, varint length)
"""
import json
import struct
import sys

from PIL import Image, ImageDraw

CELL = 0.02  # degrees (~2.2 km north-south)
W, H = int(round(360 / CELL)), int(round(180 / CELL))
BAND = 600   # rows rasterised at a time, to keep memory down


def varint(n):
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def rings(geom):
    polys = geom["coordinates"] if geom["type"] == "MultiPolygon" else [geom["coordinates"]]
    for poly in polys:
        yield poly[0]  # exterior; holes are other zones (enclaves), drawn after the zone around them


def area(ring):
    return abs(sum(x1 * y2 - x2 * y1 for (x1, y1), (x2, y2) in zip(ring, ring[1:] + ring[:1]))) / 2


def main(src, dst):
    features = json.load(open(src, encoding="utf-8"))["features"]
    zones = [""] + sorted({f["properties"]["tzid"] for f in features})
    index = {z: i for i, z in enumerate(zones)}
    # Every exterior ring with its zone, largest first, so enclaves are drawn over the zone that surrounds them
    shapes = sorted(((area(r), index[f["properties"]["tzid"]], r) for f in features for r in rings(f["geometry"])),
                    key=lambda s: -s[0])
    print(f"{len(zones) - 1} zones, {len(shapes)} rings, grid {W} x {H}")

    rows = []
    for top in range(0, H, BAND):
        h = min(BAND, H - top)
        img = Image.new("I", (W, h), 0)
        draw = ImageDraw.Draw(img)
        lat_top = 90 - top * CELL
        for _, zone, ring in shapes:
            ys = [p[1] for p in ring]
            if min(ys) > lat_top or max(ys) < lat_top - h * CELL:
                continue
            pts = [((lon + 180) / CELL, (lat_top - lat) / CELL) for lon, lat in ring]
            draw.polygon(pts, fill=zone)
        px = img.load()
        for y in range(h):
            runs, cur, n = [], px[0, y], 0
            for x in range(W):
                v = px[x, y]
                if v == cur:
                    n += 1
                else:
                    runs.append((cur, n)); cur, n = v, 1
            runs.append((cur, n))
            rows.append(runs)
        print(f"  rows {top}-{top + h - 1}")

    data, offsets = bytearray(), []
    for runs in rows:
        offsets.append(len(data))
        data += varint(len(runs))
        for zone, n in runs:
            data += varint(zone) + varint(n)

    with open(dst, "wb") as f:
        f.write(b"TZG1")
        f.write(struct.pack(">iii", W, H, int(round(CELL * 1_000_000))))
        f.write(struct.pack(">h", len(zones)))
        for z in zones:
            b = z.encode("utf-8")
            f.write(struct.pack(">B", len(b)) + b)
        f.write(struct.pack(f">{H}i", *offsets))
        f.write(data)
    print(f"wrote {dst}: {sum(len(r) for r in rows)} runs")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
