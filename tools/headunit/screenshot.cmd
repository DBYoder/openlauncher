@echo off
rem Saves a screenshot of the head unit.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0headunit-setup.ps1" screenshot %*
echo.
pause
