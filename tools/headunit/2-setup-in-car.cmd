@echo off
rem Run in the car: connects to the head unit, installs Open Launcher, grants permissions, sets it as home, saves a report.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0headunit-setup.ps1" setup %*
echo.
pause
