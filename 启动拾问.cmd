@echo off
setlocal
cd /d "%~dp0"
call npm --prefix server run local
if errorlevel 1 pause
