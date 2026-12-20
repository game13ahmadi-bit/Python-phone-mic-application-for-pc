@echo off
setlocal
cd /d "%~dp0"
title TahaMic Windows Receiver

where py >nul 2>nul
if errorlevel 1 (
  echo Python launcher was not found. Install Python 3.10 or newer first.
  echo https://www.python.org/downloads/windows/
  pause
  exit /b 1
)

if not exist ".venv\Scripts\python.exe" (
  echo Creating TahaMic virtual environment...
  py -3 -m venv .venv
  if errorlevel 1 goto failed
)

call ".venv\Scripts\activate.bat"
echo Installing or checking required audio libraries...
python -m pip install --upgrade pip
if errorlevel 1 goto failed
python -m pip install -r requirements.txt
if errorlevel 1 goto failed

echo.
echo Starting TahaMic receiver...
python server.py
if errorlevel 1 goto failed

echo.
echo TahaMic has stopped.
pause
exit /b 0

:failed
echo.
echo TahaMic could not start. Read the error shown above.
pause
exit /b 1
