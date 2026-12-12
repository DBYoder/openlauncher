@echo off
rem Installs the debug build over the optimised one (settings are kept).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0headunit-setup.ps1" debug %*
echo.
pause
