@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0voice-monitor.ps1" -InstallApk %*
if errorlevel 1 pause
