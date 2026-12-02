# Смоук-тест: запускает сервер с текущим plugins/CivNext.jar, ждёт загрузки, шлёт stop и печатает строки CivNext/ошибки из лога.
param(
    [string]$ServerDir = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path,
    [int]$TimeoutSec = 240,
    [string[]]$Commands = @()
)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')

$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = "java"
$psi.Arguments = "-Xms2G -Xmx3G -Dfile.encoding=UTF-8 -jar paper.jar --nogui"
$psi.WorkingDirectory = $ServerDir
$psi.UseShellExecute = $false
$psi.RedirectStandardInput = $true
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError = $true
$psi.StandardOutputEncoding = [Text.Encoding]::UTF8
$psi.StandardErrorEncoding = [Text.Encoding]::UTF8

$proc = [System.Diagnostics.Process]::Start($psi)
$sb = New-Object System.Text.StringBuilder
$done = $false
$sw = [Diagnostics.Stopwatch]::StartNew()
$outTask = $proc.StandardOutput.ReadToEndAsync()
$errTask = $proc.StandardError.ReadToEndAsync()

# ждём "Done (" в logs/latest.log
$log = Join-Path $ServerDir "logs\latest.log"
while ($sw.Elapsed.TotalSeconds -lt $TimeoutSec -and -not $proc.HasExited) {
    Start-Sleep -Seconds 2
    if (Test-Path $log) {
        try {
            $fs = [IO.File]::Open($log, [IO.FileMode]::Open, [IO.FileAccess]::Read, [IO.FileShare]::ReadWrite)
            $sr = New-Object IO.StreamReader($fs, [Text.Encoding]::UTF8)
            $txt = $sr.ReadToEnd(); $sr.Close(); $fs.Close()
            if ($txt -match 'Done \([\d.,]+s?\)!' -and $sw.Elapsed.TotalSeconds -gt 10) { $done = $true; break }
        } catch { }
    }
}
if ($done) {
    foreach ($c in $Commands) { $proc.StandardInput.WriteLine($c); Start-Sleep -Seconds 2 }
    Start-Sleep -Seconds 3
}
if (-not $proc.HasExited) {
    $proc.StandardInput.WriteLine("stop")
    if (-not $proc.WaitForExit(120000)) { $proc.Kill() }
}
$out = $outTask.Result + $errTask.Result
Write-Host ("=== старт {0}, done={1}, exit={2}, {3:n0} с ===" -f (Get-Date -Format HH:mm:ss), $done, $proc.ExitCode, $sw.Elapsed.TotalSeconds)
$lines = $out -split "`r?`n"
$interesting = $lines | Where-Object { $_ -match 'CivNext|ERROR|WARN.*Civ|Exception|Caused by|\tat dev\.civnext' }
$interesting | Select-Object -First 400
Write-Host ("=== строк всего: {0}, ошибок: {1} ===" -f $lines.Count, (($lines | Where-Object { $_ -match 'ERROR|Exception' }).Count))
