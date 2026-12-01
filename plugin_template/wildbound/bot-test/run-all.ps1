# Wildbound full verification cycle on the local test server (plugin_template/wildbound/run).
# 1) start server  2) /rpg selftest  3) bot gameplay "play"  4) restart server
# 5) bot "verify" (persistence)  6) extended bot checks  7) stop server
# Usage (from plugin_template/wildbound):  powershell -File bot-test/run-all.ps1 [-FreshDb]
param([switch]$FreshDb)
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
$run = Join-Path $root 'run'
$bot = $PSScriptRoot
$log = Join-Path $run 'logs\latest.log'

function Start-TestServer {
    # remove the previous log so we never mistake an old "Done" line for readiness
    if (Test-Path $log) { Remove-Item $log -Force }
    $p = Start-Process -FilePath java -ArgumentList '-Xms1G', '-Xmx2G', '-jar', 'paper.jar', '--nogui' -WorkingDirectory $run -PassThru -WindowStyle Hidden `
        -RedirectStandardOutput (Join-Path $run 'stdout.txt') -RedirectStandardError (Join-Path $run 'stderr.txt')
    Start-Sleep 4
    for ($i = 0; $i -lt 90; $i++) {
        if ((Test-Path $log) -and (Select-String -Path $log -Pattern 'Done \(' -Quiet)) { break }
        Start-Sleep 2
    }
    Select-String -Path $log -Pattern 'Wildbound enabled|Database backup|ERROR' | ForEach-Object { Write-Host ("  " + $_.Line) }
    return $p
}

function Stop-TestServer($p) {
    node (Join-Path $bot 'rcon.js') 'stop' | Out-Null
    for ($i = 0; $i -lt 40 -and -not $p.HasExited; $i++) { Start-Sleep 1 }
    Select-String -Path $log -Pattern 'Wildbound disabled' | ForEach-Object { Write-Host ("  " + $_.Line) }
}

if ($FreshDb) { Remove-Item (Join-Path $run 'plugins\Wildbound\wildbound.db*') -Force -ErrorAction SilentlyContinue }
Write-Host '== start server'; $srv = Start-TestServer
Write-Host '== /rpg selftest'; node (Join-Path $bot 'rcon.js') 'rpg selftest' | Select-String 'SelfTest result|FAIL'
Write-Host '== bot gameplay (play)'; node (Join-Path $bot 'gameplay.js') play | Select-Object -Last 1
Write-Host '== restart'; Stop-TestServer $srv; $srv = Start-TestServer
Write-Host '== bot persistence (verify)'; node (Join-Path $bot 'gameplay.js') verify | Select-Object -Last 1
Write-Host '== extended'; node (Join-Path $bot 'extended.js') | Select-Object -Last 1
Write-Host '== errors in server log'; (Get-Content $log -Encoding Default | Select-String -Pattern 'Exception|ERROR|SEVERE' | Measure-Object).Count
Write-Host '== stop'; Stop-TestServer $srv
