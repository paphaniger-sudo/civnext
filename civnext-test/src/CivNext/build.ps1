# Сборка CivNext.jar и CivNextGen.jar без Gradle: javac + jar из JDK 25 (Paper 26.x требует Java 25).
# Classpath: серверный paper-*.jar, его libraries/, WorldEdit и небольшие compile-only jar'ы из libs/.
# Использование:  powershell -File build.ps1 [-Install] [-ServerDir <папка сервера>] [-Jdk <папка JDK>]
#   -Install — резервная копия plugins\<jar>.bak-<время> и установка обоих jar в plugins сервера
#              (если сервер запущен и jar занят — кладёт в plugins\update\, Paper заменит при следующем старте).
param(
    [switch]$Install,
    [string]$ServerDir = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path,
    [string]$Jdk = "C:\mc\jdk-25"
)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
if (Test-Path (Join-Path $Jdk "bin\javac.exe")) { $env:Path = (Join-Path $Jdk "bin") + ';' + $env:Path }

$root = $PSScriptRoot
$build = Join-Path $root "build"

$paper = Get-ChildItem (Join-Path $ServerDir "versions") -Recurse -Filter "paper-*.jar" | Select-Object -First 1 -ExpandProperty FullName
if (-not $paper) { throw "В $ServerDir\versions нет paper-*.jar — запустите сервер один раз, чтобы Paper распаковал ядро" }
$worldedit = Get-ChildItem (Join-Path $ServerDir "plugins") -Filter "worldedit-bukkit-*.jar" | Where-Object { $_.Name -notmatch 'disabled' } | Select-Object -First 1 -ExpandProperty FullName
$libs = Get-ChildItem (Join-Path $ServerDir "libraries") -Recurse -Filter *.jar | Select-Object -ExpandProperty FullName
$extra = Get-ChildItem (Join-Path $root "libs") -Filter *.jar -ErrorAction SilentlyContinue | Select-Object -ExpandProperty FullName
$cp = (@($paper, $worldedit) + $libs + $extra | Where-Object { $_ }) -join ';'
Write-Host "[build] ядро: $paper"

function Build-Jar([string]$name, [string]$srcDir, [string]$resDir) {
    $classes = Join-Path $build "classes-$name"
    if (Test-Path $classes) { Remove-Item $classes -Recurse -Force }
    New-Item -ItemType Directory -Force $classes | Out-Null
    $sources = Get-ChildItem $srcDir -Recurse -Filter *.java | Select-Object -ExpandProperty FullName
    $srcList = Join-Path $build "sources-$name.txt"
    Set-Content $srcList $sources -Encoding ASCII
    Write-Host "[build] $name`: javac $($sources.Count) файлов"
    & javac -encoding UTF-8 -nowarn -parameters -d $classes -cp $cp "@$srcList"
    if ($LASTEXITCODE -ne 0) { throw "javac ($name) завершился с ошибкой" }
    robocopy $resDir $classes /E /NFL /NDL /NJH /NJS /NP | Out-Null
    $jar = Join-Path $build "$name.jar"
    if (Test-Path $jar) { Remove-Item $jar -Force }
    & jar --create --file $jar -C $classes .
    if ($LASTEXITCODE -ne 0) { throw "jar ($name) завершился с ошибкой" }
    Write-Host "[build] готово: $jar ($([math]::Round((Get-Item $jar).Length/1KB)) KB)"
    return $jar
}

New-Item -ItemType Directory -Force $build | Out-Null
$main = Build-Jar "CivNext" (Join-Path $root "src\main\java") (Join-Path $root "src\main\resources")
$gen = Build-Jar "CivNextGen" (Join-Path $root "src\gen\java") (Join-Path $root "src\gen\resources")

if ($Install) {
    $plugins = Join-Path $ServerDir "plugins"
    foreach ($j in @($main, $gen)) {
        $dst = Join-Path $plugins (Split-Path $j -Leaf)
        if (Test-Path $dst) {
            $bak = "$dst.bak-" + (Get-Date -Format "yyyyMMdd-HHmm")
            Copy-Item $dst $bak -Force
            Write-Host "[build] резервная копия: $bak"
        }
        try {
            Copy-Item $j $dst -Force
            Write-Host "[build] установлено: $dst"
        } catch {
            $upd = Join-Path $plugins "update"
            New-Item -ItemType Directory -Force $upd | Out-Null
            Copy-Item $j (Join-Path $upd (Split-Path $j -Leaf)) -Force
            Write-Host "[build] сервер держит jar — положено в $upd (заменится при следующем запуске)"
        }
    }
}
