@echo off
chcp 65001 >nul
title CivNext 1.8.9 server
cd /d "%~dp0"
set JAVA=java
if exist "C:\mc\jdk-25\bin\java.exe" set JAVA=C:\mc\jdk-25\bin\java.exe
if not exist eula.txt if exist "..\civnext-test\eula.txt" copy "..\civnext-test\eula.txt" eula.txt >nul
:: первый запуск: модели построек берутся из civnext-test (темы — родные ID 1.8, заготовки конвертируются на лету)
if not exist "plugins\CivNext\templates\themes" if exist "..\civnext-test\plugins\CivNext\templates\themes" (
  echo [CivNext] Копирую модели построек из civnext-test...
  robocopy "..\civnext-test\plugins\CivNext\templates" "plugins\CivNext\templates" /E /NFL /NDL /NJH /NJS /NP >nul
  robocopy "plugins\CivNext\wonders-1.8" "plugins\CivNext\templates\placeholders\wonders" /E /NFL /NDL /NJH /NJS /NP >nul
)
:loop
if exist backup.py (
  echo [CivNext] Бэкап перед запуском...
  python backup.py --keep 10
)
echo [CivNext] Запуск сервера 1.8.9 (PandaSpigot)...
"%JAVA%" -Xms4G -Xmx4G -Dfile.encoding=UTF-8 -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1 -jar pandaspigot.jar
echo [CivNext] Сервер остановлен. Перезапуск через 10 секунд (Ctrl+C — выход)...
timeout /t 10
goto loop
