@echo off
setlocal
cd /d "%~dp0"
call switch-miniapp-env.bat test %*
exit /b %ERRORLEVEL%
