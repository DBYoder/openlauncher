@echo off
rem Run at home, with internet: fetches adb and the latest Open Launcher APKs into this folder.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0headunit-setup.ps1" download %*
echo.
pause
