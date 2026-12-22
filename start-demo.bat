@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0scripts\start-demo.ps1"
if errorlevel 1 (
  echo.
  echo FYNORA baslatilamadi. Ayrintili log: "%TEMP%\fynora-demo"
  pause
)
endlocal
