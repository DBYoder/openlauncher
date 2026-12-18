Open Launcher head unit tools (Windows)
=======================================

At home (needs internet):
  1. Download this whole folder (or the zip) to the laptop.
  2. Double-click  1-download-at-home.cmd
     It downloads adb (Google's platform tools) and the latest Open Launcher APKs into this folder.

In the car:
  3. On the head unit: Settings > About > tap "Build number" 7 times, then
     Settings > Developer options > turn on "Wireless debugging".
  4. Put the laptop and head unit on the same Wi-Fi (a phone hotspot works).
  5. Double-click  2-setup-in-car.cmd  and answer its questions. The first time it asks for the
     pairing IP:port and 6-digit code from "Pair device with pairing code" on the head unit.
     It installs Open Launcher, grants its permissions, makes it the home app and saves a report.

Any time:
  save-log.cmd              right after a crash or freeze: system log, crash log, screenshot
  screenshot.cmd            a screenshot of the head unit
  device-info.cmd           screen size, Android version, radio apps, screenshot
  install-debug-build.cmd   switch to the debug build (settings are kept)

Everything is saved in the "reports" folder, one folder per run. Send info.txt and any logs.

If Windows says the file came from the internet and blocks it: right-click the file > Properties >
tick "Unblock" > OK, or choose "More info" > "Run anyway".
