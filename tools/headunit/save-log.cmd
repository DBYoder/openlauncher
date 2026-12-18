@echo off
rem Run right after something goes wrong: saves the system log, crash log and a screenshot.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0headunit-setup.ps1" log %*
echo.
pause
