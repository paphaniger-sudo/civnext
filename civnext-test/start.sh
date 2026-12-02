#!/usr/bin/env bash
# Запуск с автоперезапуском и бэкапом перед каждым стартом.
# Удобно запускать внутри screen/tmux:  screen -S civnext ./start.sh
cd "$(dirname "$0")"
while true; do
  echo "[CivNext] Бэкап перед запуском..."
  python3 backup.py --keep 10
  echo "[CivNext] Запуск сервера..."
  java -Xms4G -Xmx4G -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1 -Dusing.aikars.flags=https://mcflags.emc.gs -Daikars.new.flags=true -jar paper.jar --nogui
  echo "[CivNext] Сервер остановлен. Перезапуск через 10 секунд (Ctrl+C — выход)..."
  sleep 10
done
