@echo off
rem Saves the head unit details (screen size, Android version, radio apps) and a screenshot.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0headunit-setup.ps1" info %*
echo.
pause
