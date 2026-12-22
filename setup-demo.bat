@echo off
setlocal
cd /d "%~dp0"
echo FYNORA kurulumu: masaustu kisayolu ve otomatik baslangic ayarlaniyor...
echo.
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0scripts\manage-shortcuts.ps1" -Action CreateDesktop
if errorlevel 1 goto :err
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0scripts\manage-shortcuts.ps1" -Action EnableAutostart
if errorlevel 1 goto :err
echo.
echo Kurulum tamamlandi. FYNORA artik masaustu kisayoluyla ve Windows acilisinda otomatik baslar.
pause
exit /b 0
:err
echo.
echo Kurulum basarisiz oldu. Yukaridaki hata mesajina bakin.
pause
exit /b 1
endlocal
