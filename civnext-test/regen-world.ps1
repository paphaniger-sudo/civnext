# Пересоздание мира CivNext с новым генератором биомов (CivNextGen).
# Запускать при ОСТАНОВЛЕННОМ сервере: двойной клик по regen-world.bat.
# Старый мир и данные плагина не удаляются, а переносятся в backups\regen-<дата>.
$ErrorActionPreference = "Stop"
$srv = $PSScriptRoot
$port = 25570
if (Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $_.LocalPort -eq $port }) {
    Write-Host "Сервер ещё запущен (порт $port). Сначала напишите stop в консоли сервера." -ForegroundColor Red
    exit 1
}
$ts = Get-Date -Format "yyyyMMdd-HHmm"
$bk = Join-Path $srv "backups\regen-$ts"
New-Item -ItemType Directory -Force (Join-Path $bk "CivNext") | Out-Null
# Minecraft 26.x хранит все измерения внутри world\dimensions — арену боссов (factions) переносим в новый мир как есть
$arena = Join-Path $srv "world\dimensions\minecraft\factions"
$arenaKeep = $null
if (Test-Path $arena) {
    $arenaKeep = Join-Path $bk "factions-arena"
    Copy-Item $arena $arenaKeep -Recurse
}
foreach ($d in "world", "world_nether", "world_the_end") {
    $p = Join-Path $srv $d
    if (Test-Path $p) { Move-Item $p (Join-Path $bk $d); Write-Host "мир $d -> $bk" }
}
if ($arenaKeep) {
    $dst = Join-Path $srv "world\dimensions\minecraft\factions"
    New-Item -ItemType Directory -Force (Split-Path $dst) | Out-Null
    Copy-Item $arenaKeep $dst -Recurse
    Write-Host "арена боссов перенесена в новый мир"
}
foreach ($f in "data.yml", "quests-state.yml", "bosses-state.yml", "bossarena-state.yml", "pregen-state.yml", "dungeon.yml", "mapcache") {
    $p = Join-Path $srv "plugins\CivNext\$f"
    if (Test-Path $p) { Move-Item $p (Join-Path $bk "CivNext\$f"); Write-Host "данные $f -> $bk" }
}
$z = Join-Path $srv "plugins\CivNextGen\zones-world.yml"
if (Test-Path $z) { Move-Item $z (Join-Path $bk "zones-world.yml") }
# генератор мира в bukkit.yml
$bf = Join-Path $srv "bukkit.yml"
$b = [IO.File]::ReadAllText($bf)
if (-not $b.Contains("generator: CivNextGen")) {
    $b = $b.TrimEnd() + "`nworlds:`n  world:`n    generator: CivNextGen`n"
    [IO.File]::WriteAllText($bf, $b, (New-Object Text.UTF8Encoding($false)))
    Write-Host "bukkit.yml: worlds.world.generator = CivNextGen"
}
Write-Host ""
Write-Host "Готово. Запустите start.bat — мир создастся заново с крупными зонами мессы, мега-тайги и ледяных пиков," -ForegroundColor Green
Write-Host "а предгенерация сама прогрузит карту. Зоны: команда /civbiomes list (OP), карта биомов: /civbiomes map" -ForegroundColor Green
