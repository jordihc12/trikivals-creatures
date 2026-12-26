<#
.SYNOPSIS
  TrikiVals Creatures client benchmark: runs the tvc-bench scenarios in a Prism Launcher instance,
  swapping the TrikiVals jar between builds, and collects the results.

.DESCRIPTION
  Per launch: put one TrikiVals jar in the instance's mods folder, copy a fresh world from the
  template, write tvcbench/control.properties, launch the instance through Prism, wait until the
  mod writes done.properties and the game quits. Builds alternate (pre, post / post, pre, ...).
  Results: benchmark-server\results\client\<session>\<build>-r<rep>\

  Run from a PowerShell window (it does not need admin):
    cd C:\Users\jordi\Documents\Minecraft_Modding\trikivals-creatures\external_res\benchmark-server\client
    powershell -ExecutionPolicy Bypass -File .\run-client-bench.ps1 -Mode Quick
    powershell -ExecutionPolicy Bypass -File .\run-client-bench.ps1 -Mode Full
    powershell -ExecutionPolicy Bypass -File .\run-client-bench.ps1 -Mode Quick -DryRun   # plan only

.PARAMETER Mode
  Quick: 1 repetition, 7 scenarios (empty, pejelagarto300, jungle_prey, albino_prey, axolotl_prey,
         dracopez300, mixed). ~30 min.
  Full:  3 repetitions, 10 scenarios (+ jungle300, axolotl300, cod300), + 1 JFR run and
         1 half-size run per build. ~2 h 30 min.
  Custom: use -Reps / -Scenarios / -Jfr / -HalfSizeCheck as given.

.PARAMETER ResourcePack
  A resource pack zip (file name in client\resourcepacks, or a full path) loaded for the main launches,
  e.g. tvc-palgaster-128.zip. With -PackCompare every (rep, build) is run twice, without and with the
  pack (order alternating), so both are measured in the same session. Folders get a "-pack" suffix.
#>
param(
    [ValidateSet('Quick', 'Full', 'Custom')] [string] $Mode = 'Quick',
    [int] $Reps = 0,
    [string[]] $Scenarios = @(),
    [string[]] $Builds = @('pre', 'post'),
    [switch] $Jfr,
    [switch] $HalfSizeCheck,
    [int] $WindowWidth = 1920,
    [int] $WindowHeight = 1080,
    [switch] $Fullscreen,
    [int] $WarmupSeconds = 20,
    [int] $MeasureSeconds = 60,
    [int] $CooldownSeconds = 60,
    [string] $Instance = 'tvc-bench',
    [string] $PrismExe = '',
    [string] $PrismData = '',
    [string] $TemplateWorld = 'tvcbench-template',
    [string] $ResourcePack = '',
    [switch] $PackCompare,
    [switch] $AllowNonNvidia,
    [switch] $DryRun
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 2

# ------------------------------------------------------------------ paths
$BenchRoot = Split-Path -Parent $PSScriptRoot          # ...\benchmark-server
$JarFor = @{
    'pre'  = Join-Path $BenchRoot 'tvc-pre-traits.jar'
    'post' = Join-Path $BenchRoot 'tvc-post-traits.jar'
}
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
    # a portable Prism keeps its data (instances, accounts) next to the exe; an installed one in %APPDATA%
    $exeDir = if ($PrismExe) { Split-Path -Parent $PrismExe } else { $null }
    if ($exeDir -and ((Test-Path (Join-Path $exeDir 'portable.txt')) -or (Test-Path (Join-Path $exeDir 'instances')))) {
        $PrismData = $exeDir
    }
    else {
        $PrismData = Join-Path $env:APPDATA 'PrismLauncher'
    }
}
$InstanceDir = Join-Path $PrismData "instances\$Instance"
$GameDir = @('minecraft', '.minecraft') | ForEach-Object { Join-Path $InstanceDir $_ } | Where-Object { Test-Path $_ } | Select-Object -First 1
$ModsDir = if ($GameDir) { Join-Path $GameDir 'mods' } else { $null }
$SavesDir = if ($GameDir) { Join-Path $GameDir 'saves' } else { $null }

# ------------------------------------------------------------------ plan
$QuickScenarios = @('empty', 'pejelagarto300', 'jungle_prey', 'albino_prey', 'axolotl_prey', 'dracopez300', 'mixed')
$FullScenarios = @('empty', 'pejelagarto300', 'jungle300', 'jungle_prey', 'albino_prey', 'axolotl300', 'axolotl_prey', 'dracopez300', 'cod300', 'mixed')
# still known to the mod, not in the default lists (Palgaster is a test creature whose model will be redone)
$OtherScenarios = @('palgaster300', 'horse300', 'ride_palgaster', 'ride_horse')
switch ($Mode) {
    'Quick' { if ($Reps -le 0) { $Reps = 1 }; if (-not $Scenarios) { $Scenarios = $QuickScenarios } }
    'Full' {
        if ($Reps -le 0) { $Reps = 3 }; if (-not $Scenarios) { $Scenarios = $FullScenarios }
        $Jfr = $true; $HalfSizeCheck = $true
    }
    'Custom' { if ($Reps -le 0) { $Reps = 1 }; if (-not $Scenarios) { $Scenarios = $QuickScenarios } }
}
# accept "-Scenarios a,b" given as one string too
$Scenarios = @($Scenarios | ForEach-Object { $_ -split '[,\s]+' } | Where-Object { $_ })

$Session = Get-Date -Format 'yyyyMMdd-HHmm'
$ResultsDir = Join-Path $BenchRoot "results\client\$Session"
$LogFile = Join-Path $ResultsDir 'run-log.txt'

function Log([string] $msg, [string] $color = 'Gray') {
    $line = "[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $msg
    Write-Host $line -ForegroundColor $color
    if (-not $DryRun -and (Test-Path $ResultsDir)) { Add-Content -Path $LogFile -Value $line -Encoding UTF8 }
}

function Rotate([string[]] $list, [int] $by) {
    if ($list.Count -le 1) { return $list }
    $by = $by % $list.Count
    return @($list[$by..($list.Count - 1)]) + @(if ($by -gt 0) { $list[0..($by - 1)] })
}

# resource pack: file name inside client\resourcepacks or a full path
$PackPath = $null
$PackName = ''
if ($ResourcePack) {
    $PackPath = if (Test-Path $ResourcePack) { (Resolve-Path $ResourcePack).Path } else { Join-Path $PSScriptRoot "resourcepacks\$ResourcePack" }
    $PackName = Split-Path $PackPath -Leaf
}
if ($PackCompare -and -not $ResourcePack) { Write-Host "-PackCompare needs -ResourcePack <zip>" -ForegroundColor Red; exit 1 }

$Launches = New-Object System.Collections.Generic.List[object]
for ($rep = 1; $rep -le $Reps; $rep++) {
    $order = if ($rep % 2 -eq 1) { $Builds } else { @($Builds[($Builds.Count - 1)..0]) }
    foreach ($b in $order) {
        $sc = (Rotate $Scenarios ($rep - 1))
        $variants = @('')
        if ($ResourcePack -and $PackCompare) { $variants = if ($rep % 2 -eq 1) { @('', $PackName) } else { @($PackName, '') } }
        elseif ($ResourcePack) { $variants = @($PackName) }
        foreach ($pk in $variants) {
            $Launches.Add([pscustomobject]@{ Build = $b; Rep = "$rep"; Kind = $(if ($pk) { 'pack' } else { 'main' }); Pack = $pk; Scenarios = $sc; Jfr = $false; W = $WindowWidth; H = $WindowHeight })
        }
    }
}
if ($Jfr) {
    $profScen = @('jungle_prey', 'albino_prey', 'dracopez300') | Where-Object { $Scenarios -contains $_ }
    foreach ($b in $Builds) { $Launches.Add([pscustomobject]@{ Build = $b; Rep = 'jfr'; Kind = 'jfr'; Pack = ''; Scenarios = @($profScen); Jfr = $true; W = $WindowWidth; H = $WindowHeight }) }
}
if ($HalfSizeCheck) {
    $halfScen = @('dracopez300', 'mixed') | Where-Object { $Scenarios -contains $_ }
    foreach ($b in $Builds) { $Launches.Add([pscustomobject]@{ Build = $b; Rep = 'half'; Kind = 'half'; Pack = ''; Scenarios = @($halfScen); Jfr = $false; W = [int]($WindowWidth / 2); H = [int]($WindowHeight / 2) }) }
}

function ScenarioSeconds([string] $s) { if ($s -like 'ride_*') { return 10 + $MeasureSeconds + 25 } else { return $WarmupSeconds + $MeasureSeconds + 25 } }
$total = 0
foreach ($l in $Launches) { $total += 90 + $CooldownSeconds; foreach ($s in $l.Scenarios) { $total += (ScenarioSeconds $s) } }

Write-Host ""
Write-Host "TrikiVals client benchmark - mode $Mode, $Reps rep(s), builds $($Builds -join ', ')" -ForegroundColor Cyan
Write-Host ("  {0} launches, estimated {1:N0} min" -f $Launches.Count, ($total / 60)) -ForegroundColor Cyan
foreach ($l in $Launches) { Write-Host ("  {0,-5} r{1,-5} {2,4}x{3,-4} {4,-22} {5}" -f $l.Build, $l.Rep, $l.W, $l.H, $(if ($l.Pack) { "pack $($l.Pack)" } else { '' }), ($l.Scenarios -join ' ')) }
Write-Host ""

# ------------------------------------------------------------------ preflight
$problems = @()
if (-not $PrismExe -or -not (Test-Path $PrismExe)) { $problems += "Prism Launcher not found (give -PrismExe <path to prismlauncher.exe>)" }
if (-not (Test-Path $InstanceDir)) { $problems += "Prism instance '$Instance' not found in $PrismData\instances (create it, see README, or give -Instance <folder name>)" }
if (-not $GameDir) { $problems += "instance '$Instance' has no minecraft folder yet (launch it once by hand)" }
else {
    if (-not (Get-ChildItem $ModsDir -Filter 'fabric-api*.jar' -ErrorAction SilentlyContinue)) { $problems += "no fabric-api*.jar in $ModsDir" }
    if (-not (Get-ChildItem $ModsDir -Filter 'tvc-bench*.jar' -ErrorAction SilentlyContinue)) { $problems += "no tvc-bench*.jar in $ModsDir (build bench-mod and copy build\libs\tvc-bench-1.0.0.jar)" }
    if (-not (Test-Path (Join-Path $SavesDir "$TemplateWorld\level.dat"))) { $problems += "template world '$TemplateWorld' not found in $SavesDir (see README)" }
}
if ($PackPath -and -not (Test-Path $PackPath)) { $problems += "resource pack not found: $PackPath" }
foreach ($b in $Builds) { if (-not $JarFor.ContainsKey($b) -or -not (Test-Path $JarFor[$b])) { $problems += "jar for build '$b' not found ($($JarFor[$b]))" } }
foreach ($s in $Scenarios) { if ($FullScenarios -notcontains $s -and $OtherScenarios -notcontains $s) { Write-Host "note: '$s' is not a known scenario name; the mod will skip it if unknown" -ForegroundColor Yellow } }

if ($problems) {
    Write-Host "Cannot start:" -ForegroundColor Red
    $problems | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    if (-not $DryRun) { exit 1 }
}
if ($DryRun) { Write-Host "Dry run: nothing launched."; exit 0 }

New-Item -ItemType Directory -Force -Path $ResultsDir | Out-Null
Log "session $Session -> $ResultsDir" 'Cyan'

# ------------------------------------------------------------------ machine info + keep awake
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

$info = New-Object System.Collections.Generic.List[string]
# each item on its own, so one failure doesn't hide the rest; full paths (this PC's PATH lacks System32)
function Try-Info([string] $label, [scriptblock] $block) {
    try { & $block } catch { $info.Add("$label=error: $($_.Exception.Message)") }
}
Try-Info 'cpu' {
    $cpu = Get-CimInstance Win32_Processor | Select-Object -First 1
    $info.Add("cpu=$($cpu.Name.Trim()) cores=$($cpu.NumberOfCores) threads=$($cpu.NumberOfLogicalProcessors)")
}
Try-Info 'gpu' { Get-CimInstance Win32_VideoController | ForEach-Object { $info.Add("gpu=$($_.Name) driver=$($_.DriverVersion) mode=$($_.CurrentHorizontalResolution)x$($_.CurrentVerticalResolution)@$($_.CurrentRefreshRate)Hz") } }
Try-Info 'ram' { $info.Add(("ram_gb={0:N1}" -f ((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory / 1GB))) }
Try-Info 'os' { $os = Get-CimInstance Win32_OperatingSystem; $info.Add("os=$($os.Caption) $($os.Version)") }
Try-Info 'power_plan' { $info.Add("power_plan=" + ((& (Join-Path $env:SystemRoot 'System32\powercfg.exe') /getactivescheme) -join ' ')) }
Try-Info 'battery' {
    $bat = Get-CimInstance Win32_Battery -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($bat) {
        $onAc = ($bat.BatteryStatus -eq 2 -or $bat.BatteryStatus -ge 6)
        $info.Add("on_ac_power=$onAc battery_status=$($bat.BatteryStatus) charge=$($bat.EstimatedChargeRemaining)%")
        if (-not $onAc) { Log "WARNING: the laptop seems to be on battery. Plug it in (battery mode throttles CPU/GPU)." 'Yellow' }
    }
}
Try-Info 'screens' {
    Add-Type -AssemblyName System.Windows.Forms
    [System.Windows.Forms.Screen]::AllScreens | ForEach-Object { $info.Add("screen=$($_.DeviceName) $($_.Bounds.Width)x$($_.Bounds.Height) primary=$($_.Primary)") }
}
$info.Add("prism=$PrismExe instance=$InstanceDir")
foreach ($b in $Builds) {
    $h = (Get-FileHash $JarFor[$b] -Algorithm SHA256).Hash
    $info.Add("jar.$b=$($JarFor[$b]) size=$((Get-Item $JarFor[$b]).Length) modified=$((Get-Item $JarFor[$b]).LastWriteTime.ToString('s')) sha256=$h")
}
$info.Add("resource_pack=$(if ($PackPath) { "$PackPath compare=$PackCompare sha256=$((Get-FileHash $PackPath -Algorithm SHA256).Hash)" } else { 'none' })")
$info.Add("plan: mode=$Mode reps=$Reps scenarios=$($Scenarios -join ',') jfr=$Jfr half=$HalfSizeCheck window=${WindowWidth}x${WindowHeight} fullscreen=$Fullscreen warmup=$WarmupSeconds measure=$MeasureSeconds")
$info | Set-Content -Path (Join-Path $ResultsDir 'system-info.txt') -Encoding UTF8
$info | ForEach-Object { Log $_ }

$busy = Get-Process | Where-Object { $_.ProcessName -match 'chrome|msedge|firefox|discord|spotify|steam|obs64|teams' }
if ($busy) { Log ("WARNING: still running: " + (($busy | Select-Object -ExpandProperty ProcessName -Unique) -join ', ') + " (close them for cleaner numbers)") 'Yellow' }

# ------------------------------------------------------------------ helpers
function Get-GameProcess {
    # Prism passes the instance's natives folder on the java command line (with / or \)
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

function Prepare-Launch($l, [string] $outDir) {
    # mods: exactly one TrikiVals jar
    Get-ChildItem $ModsDir -File | Where-Object { $_.Name -match '^(trikivals|tvc-(pre|post)-traits)' } | Remove-Item -Force
    Copy-Item $JarFor[$l.Build] (Join-Path $ModsDir 'trikivals-creatures.jar') -Force
    # fresh world
    $world = Join-Path $SavesDir 'tvcbench'
    if (Test-Path $world) { Remove-Item $world -Recurse -Force }
    Copy-Item (Join-Path $SavesDir $TemplateWorld) $world -Recurse
    Remove-Item (Join-Path $world 'session.lock') -ErrorAction SilentlyContinue
    # resource pack: copy into the instance (the mod loads it only when listed in control.properties)
    if ($l.Pack) {
        $rpDir = Join-Path $GameDir 'resourcepacks'
        New-Item -ItemType Directory -Force -Path $rpDir | Out-Null
        Copy-Item $PackPath (Join-Path $rpDir $l.Pack) -Force
    }
    # control file (forward slashes: backslash is an escape character in .properties)
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
    $sha = (Get-FileHash $JarFor[$l.Build] -Algorithm SHA256).Hash
    $lines = @(
        'auto=true',
        'world=tvcbench',
        "scenarios=$($l.Scenarios -join ',')",
        "warmupSeconds=$WarmupSeconds",
        "measureSeconds=$MeasureSeconds",
        'rideWarmupSeconds=10',
        "jfr=$($l.Jfr.ToString().ToLower())",
        'quitWhenDone=true',
        "outDir=$($outDir.Replace('\', '/'))",
        "windowWidth=$($l.W)",
        "windowHeight=$($l.H)",
        "fullscreen=$($Fullscreen.IsPresent.ToString().ToLower())",
        'renderDistance=8',
        'simulationDistance=6',
        "tag.build=$($l.Build)",
        "tag.rep=$($l.Rep)",
        "tag.kind=$($l.Kind)",
        "resourcePacks=$($l.Pack)",
        "tag.pack=$(if ($l.Pack) { $l.Pack } else { 'none' })",
        "tag.session=$Session",
        "tag.jar=$(Split-Path $JarFor[$l.Build] -Leaf)",
        "tag.jar_sha256=$sha",
        "tag.window_requested=$($l.W)x$($l.H)"
    )
    $ctlDir = Join-Path $GameDir 'tvcbench'
    New-Item -ItemType Directory -Force -Path $ctlDir | Out-Null
    Write-Utf8NoBom (Join-Path $ctlDir 'control.properties') (($lines -join "`n") + "`n")
}

function Run-Launch($l, [int] $index) {
    $name = "$($l.Build)-r$($l.Rep)" + $(if ($l.Pack) { '-pack' } else { '' })
    $outDir = Join-Path $ResultsDir $name
    $budget = 240
    foreach ($s in $l.Scenarios) { $budget += (ScenarioSeconds $s) + 30 }
    for ($attempt = 1; $attempt -le 2; $attempt++) {
        if ($attempt -gt 1) {
            $outDir = Join-Path $ResultsDir "$name-retry"
            Log "retrying $name once" 'Yellow'
        }
        Stop-Game
        Prepare-Launch $l $outDir
        Log ("[{0}/{1}] launch {2}: {3} (budget {4} s)" -f $index, $Launches.Count, $name, ($l.Scenarios -join ' '), $budget) 'Cyan'
        Start-Process -FilePath $PrismExe -ArgumentList @('--launch', $Instance) | Out-Null
        $t0 = Get-Date
        $seenGame = $false
        $done = Join-Path $outDir 'done.properties'
        $lastLogLen = 0
        while ($true) {
            Start-Sleep -Seconds 5
            $elapsed = ((Get-Date) - $t0).TotalSeconds
            $proc = @(Get-GameProcess)
            if ($proc.Count -gt 0) { $seenGame = $true }
            # echo new RESULT lines from the mod's log
            $benchLog = Join-Path $outDir 'bench-log.txt'
            if (Test-Path $benchLog) {
                $content = @(Get-Content $benchLog -Encoding UTF8)
                if ($content.Count -gt $lastLogLen) {
                    $content[$lastLogLen..($content.Count - 1)] | Where-Object { $_ -match 'RESULT|ERROR|TIMEOUT|ABORT|WARNING|drawn|scenario ' } | ForEach-Object { Log "  mod: $_" }
                    $lastLogLen = $content.Count
                }
            }
            if (Test-Path $done) {
                $status = (Get-Content $done | Where-Object { $_ -like 'status=*' }) -replace 'status=', ''
                Log "  done: status=$status after $([int]$elapsed) s" 'Green'
                # wait for the game to quit by itself
                for ($i = 0; $i -lt 24 -and @(Get-GameProcess).Count -gt 0; $i++) { Start-Sleep -Seconds 5 }
                Stop-Game
                if ($status -eq 'failed') { break }
                if ($status -eq 'aborted') { Log "  the mod aborted the session (see bench-log.txt), not retrying" 'Red'; return $null }
                return $outDir
            }
            if ($seenGame -and $proc.Count -eq 0) { Log "  game exited without done.properties (crash?)" 'Red'; break }
            if (-not $seenGame -and $elapsed -gt 180) { Log "  game process never appeared (Prism error? login prompt?)" 'Red'; break }
            if ($elapsed -gt $budget) { Log "  timeout after $budget s" 'Red'; Stop-Game; break }
        }
        # keep the game's own log for the post-mortem
        $mcLog = Join-Path $GameDir 'logs\latest.log'
        if (Test-Path $mcLog) { New-Item -ItemType Directory -Force -Path $outDir | Out-Null; Copy-Item $mcLog (Join-Path $outDir 'latest.log') -Force }
    }
    Log "  $name FAILED twice, moving on" 'Red'
    return $null
}

function Check-FirstHeader([string] $outDir) {
    $f = Get-ChildItem $outDir -Filter '*-frames.csv' -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $f) { return }
    $head = @(Get-Content $f.FullName -TotalCount 60)
    $gpu = ($head | Where-Object { $_ -like '# gpu_renderer=*' }) -replace '# gpu_renderer=', ''
    $fb = ($head | Where-Object { $_ -like '# framebuffer=*' }) -replace '# framebuffer=', ''
    $req = ($head | Where-Object { $_ -like '# window_requested=*' }) -replace '# window_requested=', ''
    Log "  check: GPU '$gpu', framebuffer $fb (requested $req)"
    if ($gpu -notmatch 'NVIDIA' -and -not $AllowNonNvidia) {
        Log "STOP: the game ran on '$gpu', not the RTX 4070. Set javaw.exe to 'High performance' (NVIDIA) - see README - and run again, or pass -AllowNonNvidia." 'Red'
        exit 2
    }
    if (-not $Fullscreen -and $fb -and $req -and $fb -ne $req) {
        Log "WARNING: window is $fb, not $req. Untick 'Start Minecraft maximized' in the Prism instance settings (see README)." 'Yellow'
    }
}

# ------------------------------------------------------------------ run
$ok = 0
$i = 0
try {
    foreach ($l in $Launches) {
        $i++
        $out = Run-Launch $l $i
        if ($out) {
            $ok++
            if ($i -eq 1) { Check-FirstHeader $out }
        }
        if ($i -lt $Launches.Count) {
            Log "  cool-down $CooldownSeconds s"
            Start-Sleep -Seconds $CooldownSeconds
        }
    }
}
finally {
    [void][TvcAwake]::SetThreadExecutionState([uint32]2147483648)
    # leave the instance clean: no auto-run on a manual launch, post-trait jar in mods
    $ctl = Join-Path $GameDir 'tvcbench\control.properties'
    if (Test-Path $ctl) { Remove-Item $ctl -Force }
}

# merge the per-launch summaries
$all = Get-ChildItem $ResultsDir -Recurse -Filter 'summary.csv' | ForEach-Object { Import-Csv $_.FullName }
if ($all) { $all | Export-Csv (Join-Path $ResultsDir 'summary-all.csv') -NoTypeInformation -Encoding UTF8 }
Log "finished: $ok / $($Launches.Count) launches ok. Results: $ResultsDir" 'Green'
Log "next: ask Claude to analyse results\client\$Session (scripts\analyze_client.py)" 'Green'
