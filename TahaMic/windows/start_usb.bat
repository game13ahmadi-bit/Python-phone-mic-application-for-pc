@echo off
setlocal
cd /d "%~dp0"
title TahaMic USB Receiver

set "ADB="
where adb >nul 2>nul
if not errorlevel 1 set "ADB=adb"

if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"

if not defined ADB (
  echo Android Platform-Tools adb.exe was not found.
  echo Install Android SDK Platform-Tools or add adb.exe to PATH.
  pause
  exit /b 1
)

echo Checking the USB-connected Android device...
"%ADB%" start-server
"%ADB%" -d get-state >nul 2>nul
if errorlevel 1 (
  echo No authorized USB device was found.
  echo Connect the phone, enable USB debugging, and accept the authorization prompt.
  pause
  exit /b 1
)

echo Creating USB audio tunnel...
"%ADB%" -d reverse tcp:8875 tcp:8875
if errorlevel 1 (
  echo Could not create the USB tunnel.
  echo Check USB debugging and device authorization.
  pause
  exit /b 1
)

echo.
echo USB tunnel is ready.
echo Open TahaMic on the phone and tap "اتصال از طریق USB Debugging".
echo.
call "%~dp0start_windows.bat"

echo.
echo Removing the USB tunnel...
"%ADB%" -d reverse --remove tcp:8875
pause
