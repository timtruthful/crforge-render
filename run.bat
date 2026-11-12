@echo off
rem The Windows launcher: runs run.ps1 (see it, or run.bat --help), whatever the script policy.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0run.ps1" %*
exit /b %ERRORLEVEL%
