# Перевод сервера CivNext с 1.21.11 на Paper 26.2 (Java 25). Запускать при ОСТАНОВЛЕННОМ сервере.
#   powershell -File upgrade-26.2.ps1 [-Server <папка сервера>] [-Port <порт>]
# Что делает: резервная копия (мир, плагины, настройки) в backups\pre-26.2-<дата>; ядро paper.jar -> 26.2;
# WorldEdit 7.3 -> 7.4.5; свежие CivNext.jar / CivNextGen.jar из src\CivNext\build; клиент 26.2 для текстур веб-карты;
# start.bat запускает JDK 25. Сам мир Paper 26.x переносит в новую раскладку (world\dimensions\...) при первом запуске.
param(
    [string]$Server = $PSScriptRoot,
    [int]$Port = 0,
    [string]$Downloads = "C:\mc\_downloads",
    [string]$Jdk = "C:\mc\jdk-25",
    [string]$Build = "C:\mc\civnext-test\src\CivNext\build"
)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [Text.Encoding]::UTF8
if ($Port -eq 0) {
    $prop = Get-Content (Join-Path $Server "server.properties") | Where-Object { $_ -like 'server-port=*' } | Select-Object -First 1
    $Port = if ($prop) { [int]($prop -replace 'server-port=', '') } else { 25565 }
}
if (Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $_.LocalPort -eq $Port }) {
    Write-Host "Сервер ещё запущен (порт $Port). Сначала напишите stop в консоли сервера." -ForegroundColor Red
    exit 1
}
$paper = Join-Path $Downloads "paper-26.2-129.jar"
foreach ($need in @($paper, (Join-Path $Jdk "bin\java.exe"), (Join-Path $Build "CivNext.jar"), (Join-Path $Build "CivNextGen.jar"))) {
    if (-not (Test-Path $need)) { Write-Host "Не найден $need" -ForegroundColor Red; exit 1 }
}

# 1. резервная копия
$ts = Get-Date -Format "yyyyMMdd-HHmm"
$bk = Join-Path $Server "backups\pre-26.2-$ts"
New-Item -ItemType Directory -Force $bk | Out-Null
foreach ($d in "world", "world_nether", "world_the_end", "factions", "plugins", "config") {
    $p = Join-Path $Server $d
    if (Test-Path $p) {
        robocopy $p (Join-Path $bk $d) /E /XD "$p\CivNext\webmap\tiles" /NFL /NDL /NJH /NJS /NP /MT:8 | Out-Null
        Write-Host "резервная копия: $d"
    }
}
foreach ($f in "paper.jar", "start.bat", "bukkit.yml", "spigot.yml", "server.properties", "ops.json", "whitelist.json", "banned-players.json", "banned-ips.json", "usercache.json") {
    $p = Join-Path $Server $f
    if (Test-Path $p) { Copy-Item $p (Join-Path $bk $f) }
}
Write-Host "Резервная копия: $bk" -ForegroundColor Green

# 2. ядро
Copy-Item $paper (Join-Path $Server "paper.jar") -Force
Write-Host "paper.jar -> 26.2"

# 3. плагины
$plugins = Join-Path $Server "plugins"
Get-ChildItem $plugins -Filter "worldedit-bukkit-7.3*.jar" | ForEach-Object { Move-Item $_.FullName (Join-Path $bk $_.Name) -Force; Write-Host "убран $($_.Name) (не работает на 26.x)" }
Get-ChildItem $plugins -Filter "worldedit-bukkit-7.4.5*" | Where-Object { $_.Name -ne "worldedit-bukkit-7.4.5.jar" } | ForEach-Object { Move-Item $_.FullName (Join-Path $plugins "worldedit-bukkit-7.4.5.jar") -Force; Write-Host "включён WorldEdit 7.4.5" }
if (-not (Get-ChildItem $plugins -Filter "worldedit-bukkit-7.4*.jar")) { Write-Host "Внимание: WorldEdit 7.4.x для 26.2 не найден — постройки из .schem не будут вставляться" -ForegroundColor Yellow }
Copy-Item (Join-Path $Build "CivNext.jar") (Join-Path $plugins "CivNext.jar") -Force
Copy-Item (Join-Path $Build "CivNextGen.jar") (Join-Path $plugins "CivNextGen.jar") -Force
$upd = Join-Path $plugins "update"
if (Test-Path $upd) { Get-ChildItem $upd -Filter "CivNext*.jar" | ForEach-Object { Move-Item $_.FullName (Join-Path $bk "update-$($_.Name)") -Force } }
Write-Host "CivNext.jar и CivNextGen.jar обновлены"

# 4. клиент 26.2 — только для текстур веб-карты (в плагин не входит)
$client = Join-Path $Downloads "minecraft-client-26.2.jar"
if (Test-Path $client) {
    New-Item -ItemType Directory -Force (Join-Path $plugins "CivNext\webmap") | Out-Null
    Copy-Item $client (Join-Path $plugins "CivNext\webmap\client.jar") -Force
    Write-Host "текстуры веб-карты: клиент 26.2"
}

# 5. start.bat -> JDK 25
$sb = Join-Path $Server "start.bat"
if (Test-Path $sb) {
    $t = [IO.File]::ReadAllText($sb, [Text.Encoding]::UTF8)
    $java = '"' + (Join-Path $Jdk "bin\java.exe") + '"'
    if (-not $t.Contains($java)) {
        $t = [regex]::Replace($t, '(?m)^java ', "$java ")
        [IO.File]::WriteAllText($sb, $t, (New-Object Text.UTF8Encoding($false)))
        Write-Host "start.bat: Java 25 ($java)"
    }
}
Write-Host ""
Write-Host "Готово. Запустите start.bat. Первый запуск: Paper перенесёт мир в новую раскладку (ждёт 30 с с предупреждением — это нормально)," -ForegroundColor Green
Write-Host "а веб-карта один раз заново проверит плитки. Откатиться: остановить сервер и вернуть файлы из $bk" -ForegroundColor Green
