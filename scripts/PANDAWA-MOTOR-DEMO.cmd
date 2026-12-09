@echo off
setlocal
set "PANDAWA_DEMO_DATA=true"
set "PANDAWA_DATA=%LOCALAPPDATA%\PandawaMotorDemo"
start "" "%~dp0PANDAWA-MOTOR.exe"
