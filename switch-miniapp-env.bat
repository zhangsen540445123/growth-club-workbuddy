@echo off
setlocal
cd /d "%~dp0"
node "%~dp0scripts\switch-miniapp-env.cjs" %*
exit /b %ERRORLEVEL%
