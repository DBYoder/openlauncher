#!/usr/bin/env python3
"""Emulator smoke test: install the APKs, walk through the main screens, fail on any crash.

Run by CI inside an Android emulator (adb on PATH). Usage: smoke_test.py RELEASE_APK_OR_EMPTY DEBUG_APK OUT_DIR

Screens are found by their text or accessibility label in a UI Automator dump, so the test drives the real app the way
a person would. A screenshot of every step goes to OUT_DIR for the CI artifact.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.openlauncher.app"
ACTIVITY = f"{PKG}/.MainActivity"
release_apk, debug_apk, out_dir = sys.argv[1], sys.argv[2], sys.argv[3]
os.makedirs(out_dir, exist_ok=True)
step_no = 0
warnings = []


def adb(*args, check=True, timeout=60):
    r = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout)
    if check and r.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)} failed: {r.stderr.strip() or r.stdout.strip()}")
    return r.stdout


def screenshot(name):
    global step_no
    step_no += 1
    path = os.path.join(out_dir, f"{step_no:02d}-{name}.png")
    with open(path, "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=30).stdout)


def fail(message):
    screenshot("failure")
    print(f"::error::{message}")
    print("---- crash buffer ----")
    print(adb("logcat", "-b", "crash", "-d", check=False))
    print("---- app log (last 200 lines) ----")
    print("\n".join(adb("logcat", "-d", check=False).splitlines()[-200:]))
    sys.exit(1)


def check_alive(where):
    crashes = adb("logcat", "-b", "crash", "-d", check=False)
    if PKG in crashes:
        fail(f"The app crashed ({where})")
    if not adb("shell", "pidof", PKG, check=False).strip():
        fail(f"The app is not running ({where})")


def dump():
    for _ in range(5):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False, timeout=40)
        xml = adb("shell", "cat", "/sdcard/ui.xml", check=False)
        if xml.lstrip().startswith("<?xml"):
            try:
                return ET.fromstring(xml)
            except ET.ParseError:
                pass
        time.sleep(1)
    return None


def find(labels, root=None):
    root = root if root is not None else dump()
    if root is None:
        return None
    for node in root.iter("node"):
        for attr in ("text", "content-desc"):
            if node.get(attr) in labels:
                m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    return node.get(attr), ((x1 + x2) // 2, (y1 + y2) // 2)
    return None


def wait_for(labels, timeout=20):
    labels = [labels] if isinstance(labels, str) else labels
    end = time.time() + timeout
    while time.time() < end:
        hit = find(labels)
        if hit:
            return hit
        time.sleep(1)
    return None


def tap(labels, timeout=20, where=None):
    hit = wait_for(labels, timeout)
    if not hit:
        fail(f"Could not find {labels} ({where or 'tap'})")
    adb("shell", "input", "tap", str(hit[1][0]), str(hit[1][1]))
    time.sleep(1.5)
    return hit[0]


def scroll_to(labels, swipes=12):
    labels = [labels] if isinstance(labels, str) else labels
    size = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size")).groups()
    w, h = sorted(map(int, size), reverse=True)  # landscape
    for _ in range(swipes):
        hit = find(labels)
        if hit:
            return hit
        adb("shell", "input", "swipe", str(w * 2 // 3), str(h * 3 // 4), str(w * 2 // 3), str(h // 4), "300")
        time.sleep(0.8)
    return None


def nmea_rmc(lat, lon, knots):
    """A $GPRMC sentence (position, speed over ground) for the emulator's GPS."""
    def dm(v, deg_digits):
        d = int(abs(v))
        return f"{d:0{deg_digits}d}{(abs(v) - d) * 60:07.4f}"
    t = time.gmtime()
    body = (f"GPRMC,{t.tm_hour:02d}{t.tm_min:02d}{t.tm_sec:02d}.00,A,{dm(lat, 2)},{'N' if lat >= 0 else 'S'},"
            f"{dm(lon, 3)},{'E' if lon >= 0 else 'W'},{knots:.1f},270.0,{t.tm_mday:02d}{t.tm_mon:02d}{t.tm_year % 100:02d},,,A")
    checksum = 0
    for ch in body:
        checksum ^= ord(ch)
    return f"${body}*{checksum:02X}"


def launch():
    adb("logcat", "-c", check=False)
    adb("logcat", "-b", "crash", "-c", check=False)
    adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    time.sleep(4)
    check_alive("launch")


# ── Setup ────────────────────────────────────────────────────────────────────
for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
    adb("shell", "settings", "put", "global", key, "0", check=False)

first_apk = release_apk if release_apk and os.path.isfile(release_apk) else debug_apk
print(f"Installing {first_apk}")
adb("install", "-r", first_apk, timeout=180)
for perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS"):
    adb("shell", "pm", "grant", PKG, f"android.permission.{perm}", check=False)

# ── First launch: onboarding ─────────────────────────────────────────────────
launch()
screenshot("onboarding")
for _ in range(8):
    if find(["MY CAR"]):
        break
    tap(["GET STARTED", "CONTINUE", "SKIP FOR NOW", "FINISH SETUP"], where="onboarding")
    check_alive("onboarding")
if not wait_for("MY CAR", 20):
    fail("Home screen did not appear after onboarding")
screenshot("home")
check_alive("home")

# ── App library ──────────────────────────────────────────────────────────────
tap("Apps", where="sidebar")
time.sleep(3)
screenshot("apps")
check_alive("app library")

# ── Settings ─────────────────────────────────────────────────────────────────
tap("Settings", where="sidebar")
if not wait_for("SETTINGS"):
    fail("Settings did not open")
screenshot("settings")
check_alive("settings")

if scroll_to("Show colour roles"):
    tap("Show colour roles", where="colour roles")
    # The button turns into "Hide colour roles"; the list opens below it, often past the bottom of the screen
    if not wait_for("Hide colour roles", 10):
        fail("Colour roles did not expand")
    if scroll_to("Inactive Surfaces", swipes=4):
        screenshot("colour-roles")
    else:
        warnings.append("Colour roles expanded but the role list was not found")
    check_alive("colour roles")
else:
    warnings.append("Colour Roles row not found")

if scroll_to("Crash Log", swipes=20):
    tap("Crash Log", where="crash log")
    if not wait_for("No crashes recorded.", 10):
        fail("Crash log dialog did not show 'No crashes recorded.'")
    screenshot("crash-log")
    tap("CLOSE", where="crash log dialog")
    check_alive("crash log")
else:
    fail("Crash Log row not found in Settings")

# ── Driving lock, with a simulated drive through the emulator's GPS ──────────
tap("Home", where="sidebar")
lat, lon = 38.4496, -78.8689
for i in range(8):
    adb("emu", "geo", "nmea", nmea_rmc(lat, lon - i * 0.0003, 40.0), check=False)  # ~74 km/h
    time.sleep(1)
tap("Settings", where="sidebar during drive")
adb("emu", "geo", "nmea", nmea_rmc(lat, lon - 0.003, 40.0), check=False)
if wait_for("SETTINGS ARE LOCKED WHILE DRIVING", 10):
    screenshot("locked-while-driving")
    for i in range(8):
        adb("emu", "geo", "nmea", nmea_rmc(lat, lon - 0.003, 0.0), check=False)
        time.sleep(1)
    if find(["SETTINGS ARE LOCKED WHILE DRIVING"]):
        warnings.append("Settings stayed locked 8 s after the simulated car stopped")
    else:
        screenshot("unlocked-after-stop")
else:
    warnings.append("Settings did not lock during the simulated drive (emulator GPS may not report speed)")
check_alive("driving lock")

# ── Update: install the debug APK over the release one; settings must survive ─
if first_apk != debug_apk:
    print(f"Installing {debug_apk} over the release build")
    adb("install", "-r", debug_apk, timeout=180)
    launch()
    if not wait_for("MY CAR", 20):
        fail("After updating to the debug APK, Home did not appear (settings lost or crash)")
    screenshot("home-after-update")
    check_alive("after update")

for w in warnings:
    print(f"::warning::{w}")
print("Smoke test passed" + (f" with {len(warnings)} warning(s)" if warnings else ""))
