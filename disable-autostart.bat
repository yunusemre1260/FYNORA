@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0scripts\manage-shortcuts.ps1" -Action DisableAutostart
if errorlevel 1 (
  echo.
  echo Otomatik baslangic devre disi birakilamadi. Yukaridaki hata mesajina bakin.
  pause
  exit /b 1
)
pause
endlocal
