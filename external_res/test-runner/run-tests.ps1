<#
.SYNOPSIS
  TrikiVals Creatures automated test session: builds the mod + tvc-tests.jar, runs the chosen presets in the
  tvc-test Prism instance, and collects the report.

.DESCRIPTION
  One launch: put the freshly built TrikiVals jar and tvc-tests.jar in the instance's mods folder, copy a fresh
  world from the template, write tvctest/control.properties, launch the instance through Prism, wait until the
  test mod writes done.properties and the game quits (retry once on a crash or timeout).
  Results: test-runner\results\<session>\ (report.csv, session-log.txt, screenshots\, latest.log, done.properties).

  Run from a PowerShell window (no admin needed):
    cd C:\Users\jordi\Documents\Minecraft_Modding\trikivals-creatures\external_res\test-runner
    powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -SetupInstance        # once (Prism closed)
    powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -Preset region
    powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -Preset region -DryRun  # checks + plan only

.PARAMETER Preset
  One or more presets (region, all). "all" runs every preset.

.PARAMETER Creatures
  Creatures whose spawning to test (e.g. pejelagarto,dracopez). Without it: every creature with natural spawns.

.PARAMETER SetupInstance
  Creates the tvc-test instance by copying tvc-bench (same Minecraft, Fabric, Java and window settings), without
  the bench mod, and copies the bench's template world. Close Prism first. Then exits.

.PARAMETER SkipBuild
  Use the jars already built (build\libs and region-spawning\build\libs) instead of running "gradlew build testsJar".
#>
param(
    [string[]] $Preset = @('region'),
    [string[]] $Creatures = @(),
    [switch] $SetupInstance,
    [switch] $SkipBuild,
    [switch] $NoScreenshots,
    [int] $TimeoutMinutes = 30,
    [string] $Instance = 'tvc-test',
    [string] $BenchInstance = 'tvc-bench',
    [string] $PrismExe = '',
    [string] $PrismData = '',
    [string] $TemplateWorld = 'tvctest-template',
    [switch] $DryRun
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 2

# ------------------------------------------------------------------ paths
$RunnerDir = $PSScriptRoot                                   # ...\external_res\test-runner
$RepoRoot = Split-Path -Parent (Split-Path -Parent $RunnerDir) # ...\Minecraft_Modding\trikivals-creatures
$ProjectDir = Join-Path $RepoRoot 'trikivals-creatures'
$LibsDir = Join-Path $ProjectDir 'build\libs'
$AddonLibsDir = Join-Path $ProjectDir 'region-spawning\build\libs'

if (-not $PrismExe) {
    # portable copies first (Jordi's: Desktop\MINECRAFT\Tools\PrismLauncher-Windows-MinGW-w64-Portable-<version>), then installed ones
    $candidates = @()
    $candidates += @(Get-ChildItem (Join-Path $env:USERPROFILE 'Desktop\MINECRAFT\Tools'), (Join-Path $env:USERPROFILE 'Desktop\MINECRAFT') -Directory -Filter 'PrismLauncher*' -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | ForEach-Object { Join-Path $_.FullName 'prismlauncher.exe' })
    $candidates += @(
        (Join-Path $env:LOCALAPPDATA 'Programs\PrismLauncher\prismlauncher.exe'),
        (Join-Path $env:ProgramFiles 'PrismLauncher\prismlauncher.exe'),
        (Join-Path $env:APPDATA 'PrismLauncher\prismlauncher.exe')
    )
    $PrismExe = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
}
if (-not $PrismData) {
    $exeDir = if ($PrismExe) { Split-Path -Parent $PrismExe } else { $null }
    if ($exeDir -and ((Test-Path (Join-Path $exeDir 'portable.txt')) -or (Test-Path (Join-Path $exeDir 'instances')))) {
        $PrismData = $exeDir
    }
    else {
        $PrismData = Join-Path $env:APPDATA 'PrismLauncher'
    }
}
$InstancesDir = Join-Path $PrismData 'instances'
$InstanceDir = Join-Path $InstancesDir $Instance
$BenchDir = Join-Path $InstancesDir $BenchInstance

function Game-Dir([string] $instanceDir) {
    @('minecraft', '.minecraft') | ForEach-Object { Join-Path $instanceDir $_ } | Where-Object { Test-Path $_ } | Select-Object -First 1
}

# accept "-Preset a,b" given as one string too
$Preset = @($Preset | ForEach-Object { $_ -split '[,\s]+' } | Where-Object { $_ } | ForEach-Object { $_.ToLower() })
$Creatures = @($Creatures | ForEach-Object { $_ -split '[,\s]+' } | Where-Object { $_ } | ForEach-Object { $_.ToLower() })
$KnownPresets = @('region', 'all')

# ------------------------------------------------------------------ one-time setup
if ($SetupInstance) {
    Write-Host "Setting up Prism instance '$Instance' from '$BenchInstance'" -ForegroundColor Cyan
    if (Get-Process -Name 'prismlauncher' -ErrorAction SilentlyContinue) {
        Write-Host "Close Prism Launcher first (it only sees new instances after a restart)." -ForegroundColor Red; exit 1
    }
    if (-not (Test-Path $BenchDir)) { Write-Host "Bench instance not found: $BenchDir (create tvc-test by hand, see README)" -ForegroundColor Red; exit 1 }
    if (Test-Path $InstanceDir) { Write-Host "'$Instance' already exists: $InstanceDir (delete it first to set it up again)" -ForegroundColor Yellow; exit 1 }
    $benchGame = Game-Dir $BenchDir
    if (-not $benchGame) { Write-Host "Bench instance has no minecraft folder" -ForegroundColor Red; exit 1 }
    if ($DryRun) { Write-Host "Dry run: would copy $BenchDir -> $InstanceDir"; exit 0 }

    New-Item -ItemType Directory -Force -Path $InstanceDir | Out-Null
    # instance files (instance.cfg, mmc-pack.json, icon...) + the game folder without worlds, results and logs
    Get-ChildItem $BenchDir -File | Copy-Item -Destination $InstanceDir
    $gameName = Split-Path $benchGame -Leaf
    $newGame = Join-Path $InstanceDir $gameName
    New-Item -ItemType Directory -Force -Path $newGame | Out-Null
    $skip = @('saves', 'tvcbench', 'logs', 'crash-reports', 'screenshots', 'resourcepacks', 'mods')
    Get-ChildItem $benchGame | Where-Object { $skip -notcontains $_.Name } | Copy-Item -Destination $newGame -Recurse
    # mods: Fabric API only (the script adds TrikiVals + tvc-tests.jar for each run)
    $newMods = Join-Path $newGame 'mods'
    New-Item -ItemType Directory -Force -Path $newMods | Out-Null
    Get-ChildItem (Join-Path $benchGame 'mods') -Filter 'fabric-api*.jar' | Copy-Item -Destination $newMods
    # template world: a copy of the bench's (superflat, seed 20261203, no structures, creative, cheats on)
    $benchTemplate = Join-Path $benchGame 'saves\tvcbench-template'
    if (Test-Path $benchTemplate) {
        New-Item -ItemType Directory -Force -Path (Join-Path $newGame 'saves') | Out-Null
        Copy-Item $benchTemplate (Join-Path $newGame "saves\$TemplateWorld") -Recurse
        Remove-Item (Join-Path $newGame "saves\$TemplateWorld\session.lock") -ErrorAction SilentlyContinue
    }
    else {
        Write-Host "No tvcbench-template in the bench instance: create the template world by hand (README step 3)." -ForegroundColor Yellow
    }
    # instance name shown in Prism
    $cfg = Join-Path $InstanceDir 'instance.cfg'
    if (Test-Path $cfg) {
        $lines = Get-Content $cfg | ForEach-Object { if ($_ -like 'name=*') { "name=$Instance" } else { $_ } }
        $lines | Set-Content -Path $cfg -Encoding UTF8
    }
    Write-Host "Done: $InstanceDir" -ForegroundColor Green
    Write-Host "Start Prism once to check that '$Instance' shows up, then run: .\run-tests.ps1 -Preset region" -ForegroundColor Green
    exit 0
}

# ------------------------------------------------------------------ build
$Session = Get-Date -Format 'yyyyMMdd-HHmm'
$ResultsDir = Join-Path $RunnerDir "results\$Session"
$LogFile = Join-Path $ResultsDir 'run-log.txt'

function Log([string] $msg, [string] $color = 'Gray') {
    $line = "[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $msg
    Write-Host $line -ForegroundColor $color
    if (-not $DryRun -and (Test-Path $ResultsDir)) { Add-Content -Path $LogFile -Value $line -Encoding UTF8 }
}

Write-Host ""
Write-Host "TrikiVals automated tests - presets: $($Preset -join ', ')" -ForegroundColor Cyan
Write-Host "  creatures: $(if ($Creatures.Count) { $Creatures -join ', ' } else { 'all with natural spawns' })"
foreach ($p in $Preset) { if ($KnownPresets -notcontains $p) { Write-Host "note: '$p' is not a known preset ($($KnownPresets -join ', ')); the mod will report it as skipped" -ForegroundColor Yellow } }

if (-not $SkipBuild -and -not $DryRun) {
    Write-Host "Building the mod and tvc-tests.jar (gradlew build testsJar)..." -ForegroundColor Cyan
    Push-Location $ProjectDir
    try {
        & .\gradlew.bat build testsJar --console=plain
        if ($LASTEXITCODE -ne 0) { Write-Host "Gradle build failed (exit $LASTEXITCODE). Fix it (or send Claude the error) and run again." -ForegroundColor Red; exit 1 }
    }
    finally { Pop-Location }
}

$ModJar = Get-ChildItem $LibsDir -Filter 'trikivals-creatures-*.jar' -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notmatch '-(sources|dev)\.jar$' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
$AddonJar = Get-ChildItem $AddonLibsDir -Filter 'trikivals-region-spawning-*.jar' -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notmatch '-(sources|dev)\.jar$' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
$TestsJar = Join-Path $AddonLibsDir 'tvc-tests.jar'

# ------------------------------------------------------------------ preflight
$GameDir = Game-Dir $InstanceDir
$ModsDir = if ($GameDir) { Join-Path $GameDir 'mods' } else { $null }
$SavesDir = if ($GameDir) { Join-Path $GameDir 'saves' } else { $null }
$problems = @()
if (-not $PrismExe -or -not (Test-Path $PrismExe)) { $problems += "Prism Launcher not found (give -PrismExe <path to prismlauncher.exe>)" }
if (-not (Test-Path $InstanceDir)) { $problems += "Prism instance '$Instance' not found in $InstancesDir (run with -SetupInstance once, see README)" }
elseif (-not $GameDir) { $problems += "instance '$Instance' has no minecraft folder" }
else {
    if (-not (Get-ChildItem $ModsDir -Filter 'fabric-api*.jar' -ErrorAction SilentlyContinue)) { $problems += "no fabric-api*.jar in $ModsDir" }
    if (Get-ChildItem $ModsDir -Filter 'tvc-bench*.jar' -ErrorAction SilentlyContinue) { $problems += "tvc-bench jar in ${ModsDir}: remove it (the test instance must not run the benchmark)" }
    if (-not (Test-Path (Join-Path $SavesDir "$TemplateWorld\level.dat"))) { $problems += "template world '$TemplateWorld' not found in $SavesDir (see README)" }
}
if (-not $ModJar) { $problems += "no trikivals-creatures-*.jar in $LibsDir (build the mod)" }
if (-not $AddonJar) { $problems += "no trikivals-region-spawning-*.jar in $AddonLibsDir (build the mod)" }
if (-not (Test-Path $TestsJar)) { $problems += "no tvc-tests.jar in $AddonLibsDir (gradlew testsJar)" }

if ($problems) {
    Write-Host "Cannot start:" -ForegroundColor Red
    $problems | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    exit 1
}
Write-Host ("  mod jar:   {0} ({1})" -f $ModJar.Name, $ModJar.LastWriteTime.ToString('s'))
Write-Host ("  tests jar: tvc-tests.jar ({0})" -f (Get-Item $TestsJar).LastWriteTime.ToString('s'))
Write-Host ("  instance:  {0}" -f $InstanceDir)
if ($DryRun) { Write-Host "Dry run: nothing launched."; exit 0 }

New-Item -ItemType Directory -Force -Path $ResultsDir | Out-Null
Log "session $Session -> $ResultsDir" 'Cyan'

# ------------------------------------------------------------------ keep awake + info
if (-not ('TvcAwake' -as [type])) {
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class TvcAwake {
    [DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint esFlags);
}
'@
}
# ES_CONTINUOUS | ES_SYSTEM_REQUIRED | ES_DISPLAY_REQUIRED: no sleep / screen off while the script runs
[void][TvcAwake]::SetThreadExecutionState([uint32]2147483651)

$ModSha = (Get-FileHash $ModJar.FullName -Algorithm SHA256).Hash
$TestsSha = (Get-FileHash $TestsJar -Algorithm SHA256).Hash
$Branch = ''
$headFile = Join-Path $RepoRoot '.git\HEAD'
if (Test-Path $headFile) { $Branch = ((Get-Content $headFile -TotalCount 1) -replace '^ref: refs/heads/', '').Trim() }
@(
    "session=$Session",
    "presets=$($Preset -join ',')",
    "creatures=$($Creatures -join ',')",
    "git_branch=$Branch",
    "mod_jar=$($ModJar.FullName) modified=$($ModJar.LastWriteTime.ToString('s')) sha256=$ModSha",
    "tests_jar=$TestsJar modified=$((Get-Item $TestsJar).LastWriteTime.ToString('s')) sha256=$TestsSha",
    "prism=$PrismExe instance=$InstanceDir"
) | Set-Content -Path (Join-Path $ResultsDir 'system-info.txt') -Encoding UTF8
Log "branch $Branch, $($ModJar.Name) sha256 $($ModSha.Substring(0, 12))..."

# ------------------------------------------------------------------ helpers
function Get-GameProcess {
    # Prism passes the instance's folder on the java command line (with / or \)
    $needle = $InstanceDir.ToLower().Replace('/', '\')
    Get-CimInstance Win32_Process -Filter "Name='javaw.exe' OR Name='java.exe'" |
        Where-Object { $_.CommandLine -and $_.CommandLine.ToLower().Replace('/', '\').Contains($needle) }
}

function Stop-Game {
    Get-GameProcess | ForEach-Object { Log "killing game process $($_.ProcessId)" 'Yellow'; Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
}

function Write-Utf8NoBom([string] $path, [string] $text) {
    [System.IO.File]::WriteAllText($path, $text, (New-Object System.Text.UTF8Encoding $false))
}

function Prepare-Launch([string] $outDir) {
    # mods: exactly this build of both TrikiVals mods + tvc-tests.jar
    Get-ChildItem $ModsDir -File | Where-Object { $_.Name -match '^(trikivals|tvc-tests)' } | Remove-Item -Force
    Copy-Item $ModJar.FullName (Join-Path $ModsDir 'trikivals-creatures.jar') -Force
    Copy-Item $AddonJar.FullName (Join-Path $ModsDir 'trikivals-region-spawning.jar') -Force
    Copy-Item $TestsJar (Join-Path $ModsDir 'tvc-tests.jar') -Force
    # fresh world
    $world = Join-Path $SavesDir 'tvctest'
    if (Test-Path $world) { Remove-Item $world -Recurse -Force }
    Copy-Item (Join-Path $SavesDir $TemplateWorld) $world -Recurse
    Remove-Item (Join-Path $world 'session.lock') -ErrorAction SilentlyContinue
    # control file (forward slashes: backslash is an escape character in .properties)
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
    $lines = @(
        'auto=true',
        'world=tvctest',
        "presets=$($Preset -join ',')",
        "creatures=$($Creatures -join ',')",
        'quitWhenDone=true',
        "screenshots=$((-not $NoScreenshots).ToString().ToLower())",
        "outDir=$($outDir.Replace('\', '/'))",
        "tag.session=$Session",
        "tag.git_branch=$Branch",
        "tag.mod_jar=$($ModJar.Name)",
        "tag.addon_jar=$($AddonJar.Name)",
        "tag.mod_sha256=$ModSha",
        "tag.tests_sha256=$TestsSha"
    )
    $ctlDir = Join-Path $GameDir 'tvctest'
    New-Item -ItemType Directory -Force -Path $ctlDir | Out-Null
    Write-Utf8NoBom (Join-Path $ctlDir 'control.properties') (($lines -join "`n") + "`n")
}

function Run-Session {
    $budget = $TimeoutMinutes * 60
    for ($attempt = 1; $attempt -le 2; $attempt++) {
        $outDir = if ($attempt -eq 1) { $ResultsDir } else { Join-Path $ResultsDir 'retry' }
        if ($attempt -gt 1) { Log "retrying once" 'Yellow' }
        Stop-Game
        Prepare-Launch $outDir
        Log "launch: presets $($Preset -join ', ') (budget $budget s)" 'Cyan'
        Start-Process -FilePath $PrismExe -ArgumentList @('--launch', $Instance) | Out-Null
        $t0 = Get-Date
        $seenGame = $false
        $done = Join-Path $outDir 'done.properties'
        $sessionLog = Join-Path $outDir 'session-log.txt'
        $lastLen = 0
        $result = $null
        while ($true) {
            Start-Sleep -Seconds 5
            $elapsed = ((Get-Date) - $t0).TotalSeconds
            $proc = @(Get-GameProcess)
            if ($proc.Count -gt 0) { $seenGame = $true }
            # echo the mod's progress
            if (Test-Path $sessionLog) {
                $content = @(Get-Content $sessionLog -Encoding UTF8)
                if ($content.Count -gt $lastLen) {
                    $content[$lastLen..($content.Count - 1)] | Where-Object { $_ -match 'RESULT|FAIL|SKIP|step |session |running ' } | ForEach-Object {
                        $color = if ($_ -match 'FAIL') { 'Red' } elseif ($_ -match 'SKIP') { 'Yellow' } else { 'Gray' }
                        Log "  $_" $color
                    }
                    $lastLen = $content.Count
                }
            }
            if (Test-Path $done) {
                $status = (Get-Content $done | Where-Object { $_ -like 'status=*' }) -replace 'status=', ''
                Log "  done: status=$status after $([int]$elapsed) s" 'Green'
                for ($i = 0; $i -lt 24 -and @(Get-GameProcess).Count -gt 0; $i++) { Start-Sleep -Seconds 5 }
                Stop-Game
                $result = if ($status -eq 'failed') { $null } else { $outDir }
                break
            }
            if ($seenGame -and $proc.Count -eq 0) { Log "  game exited without done.properties (crash?)" 'Red'; break }
            if (-not $seenGame -and $elapsed -gt 180) { Log "  game process never appeared (Prism error? login prompt?)" 'Red'; break }
            if ($elapsed -gt $budget) { Log "  timeout after $budget s" 'Red'; Stop-Game; break }
        }
        # keep the game's own log (warnings such as [Region data], stack traces)
        $mcLog = Join-Path $GameDir 'logs\latest.log'
        if (Test-Path $mcLog) { New-Item -ItemType Directory -Force -Path $outDir | Out-Null; Copy-Item $mcLog (Join-Path $outDir 'latest.log') -Force }
        if ($result) { return $result }
    }
    Log "session FAILED twice" 'Red'
    return $null
}

# ------------------------------------------------------------------ run
$out = $null
try {
    $out = Run-Session
}
finally {
    [void][TvcAwake]::SetThreadExecutionState([uint32]2147483648)
    # leave the instance clean: no auto-run on a manual launch
    $ctl = Join-Path $GameDir 'tvctest\control.properties'
    if (Test-Path $ctl) { Remove-Item $ctl -Force }
}

if ($out) {
    $done = Get-Content (Join-Path $out 'done.properties')
    $passed = ($done | Where-Object { $_ -like 'passed=*' }) -replace 'passed=', ''
    $failed = ($done | Where-Object { $_ -like 'failed=*' }) -replace 'failed=', ''
    $skipped = ($done | Where-Object { $_ -like 'skipped=*' }) -replace 'skipped=', ''
    $color = if ($failed -ne '0') { 'Red' } else { 'Green' }
    Log "finished: $passed passed, $failed failed, $skipped skipped. Results: $out" $color
}
Log "next: ask Claude to analyse test-runner\results\$Session" 'Green'
