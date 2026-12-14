@echo off
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (
  echo Java 17 or newer is needed. Install it from https://adoptium.net and run this again.
  pause
  exit /b 1
)
call gradlew.bat run
if errorlevel 1 pause
