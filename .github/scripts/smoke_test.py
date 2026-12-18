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


def find_prefix(prefix, root=None):
    root = root if root is not None else dump()
    for node in (root.iter("node") if root is not None else []):
        if (node.get("text") or "").startswith(prefix):
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
            if m:
                x1, y1, x2, y2 = map(int, m.groups())
                return node.get("text"), ((x1 + x2) // 2, (y1 + y2) // 2)
    return None


def scroll_to_prefix(prefix, swipes=12):
    size = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size")).groups()
    w, h = sorted(map(int, size), reverse=True)
    for _ in range(swipes):
        hit = find_prefix(prefix)
        if hit:
            return hit
        adb("shell", "input", "swipe", str(w * 2 // 3), str(h * 3 // 4), str(w * 2 // 3), str(h // 4), "300")
        time.sleep(0.8)
    return None


def checkable_near(y):
    """Centre of the checkable node (a Switch) whose centre is closest to height y."""
    root = dump()
    best = None
    for node in (root.iter("node") if root is not None else []):
        if node.get("checkable") != "true":
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            c = ((x1 + x2) // 2, (y1 + y2) // 2)
            if best is None or abs(c[1] - y) < abs(best[1] - y):
                best = c
    return best if best and abs(best[1] - y) < 120 else None


def switch_for(label, tries=3):
    """The switch on the row labelled [label]. A row found at the bottom edge can have its switch cut off, so the
    list is nudged up a little and searched again."""
    size = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size")).groups()
    w, h = sorted(map(int, size), reverse=True)  # landscape
    for _ in range(tries):
        row = find([label])
        if row:
            sw = checkable_near(row[1][1])
            if sw:
                return sw
        adb("shell", "input", "swipe", str(w * 2 // 3), str(h * 3 // 4), str(w * 2 // 3), str(h // 2), "300")
        time.sleep(0.8)
    return None


def wait_gone(label, timeout=10):
    end = time.time() + timeout
    while time.time() < end:
        if not find([label]):
            return True
        time.sleep(1)
    return False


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

# ── Developer options and simulated drive ──────────────────────
version = scroll_to_prefix("v0.0.5", swipes=25)
if not version:
    fail("Version line not found at the bottom of Settings")
for _ in range(7):
    adb("shell", "input", "tap", str(version[1][0]), str(version[1][1]))
    time.sleep(0.3)
row = scroll_to("Simulated Drive", swipes=6)
if not row:
    fail("Developer options did not appear after tapping the version line 7 times")
switch = switch_for("Simulated Drive")
if not switch:
    fail("No switch next to Simulated Drive")
adb("shell", "input", "tap", str(switch[0]), str(switch[1]))
if not wait_for("SIMULATED DRIVE", 10):
    fail("Simulated drive banner did not appear")
check_alive("simulated drive")
# Let it drive for a while (town speed), then stop it from the banner
time.sleep(8)
check_alive("simulated drive running")
screenshot("simulated-drive")
tap("SIMULATED DRIVE", where="simulated drive banner")
if not wait_gone("SIMULATED DRIVE", 10):
    fail("Simulated drive banner still shown after tapping it")
if find(["SIMULATED DRIVE"]):
    fail("Simulated drive banner still shown after stopping it")
check_alive("simulated drive stopped")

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
