@echo off
cd /d "%~dp0"
where jpackage >nul 2>nul
if errorlevel 1 (
  echo JDK 17 or newer with jpackage is needed. Install it from https://adoptium.net and run this again.
  pause
  exit /b 1
)
call gradlew.bat installDist
if errorlevel 1 ( pause & exit /b 1 )
if exist dist rmdir /s /q dist
jpackage --type app-image --name Mevora --input build\install\Mevora\lib --main-jar mevora-desktop.jar --main-class mevora.MainKt --dest dist
if errorlevel 1 ( pause & exit /b 1 )
echo.
echo Done. Your app is in dist\Mevora\Mevora.exe  (copy the whole Mevora folder anywhere).
pause
