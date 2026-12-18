<#
.SYNOPSIS
    Sets up Open Launcher on the head unit over ADB and collects what is needed for testing.

.DESCRIPTION
    Easiest: double-click headunit-setup.cmd (same folder), which runs this script with "setup".
    From a PowerShell window in this folder:

        powershell -ExecutionPolicy Bypass -File .\headunit-setup.ps1 [command] [-Address IP:port]

    Commands:
        setup       (default) connect, install the optimised APK, grant permissions, make it the home app,
                    then save a report (device info, screenshot)
        download    fetch adb and the latest APKs; do this at home, before going out to the car
        connect     only pair / connect to the head unit
        info        save device info and a screenshot to a new report folder
        screenshot  save a screenshot
        log         save the system log, crash log and a screenshot (run right after something goes wrong)
        debug       install the debug APK over the optimised one (settings are kept)

    Reports go to the "reports" folder next to this script, one folder per run.

.PARAMETER Address
    The IP:port shown on the head unit's Wireless debugging screen, to skip the prompt.
#>
param(
    [ValidateSet('setup', 'download', 'connect', 'info', 'screenshot', 'log', 'debug', 'help')]
    [string]$Command = 'setup',
    [string]$Address = ''
)

# Native tools (adb) write normal messages to stderr; 'Stop' would turn those into errors in Windows PowerShell 5.1
$ErrorActionPreference = 'Continue'
$ProgressPreference = 'SilentlyContinue' # Invoke-WebRequest is very slow with its progress bar on 5.1

$Pkg          = 'com.openlauncher.app'
$ReleaseBase  = 'https://github.com/DBYoder/openlauncher/releases/download/trip-dashboard-latest'
$ToolsZipUrl  = 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip'
$Here         = $PSScriptRoot
$ReleaseApk   = Join-Path $Here 'openlauncher-trip.apk'
$DebugApk     = Join-Path $Here 'openlauncher-trip-debug.apk'
$ReportRoot   = Join-Path $Here 'reports'
$script:AdbExe = $null

# --- Output helpers ---
function Say($text)  { Write-Host "`n== $text" -ForegroundColor Cyan }
function Ok($text)   { Write-Host "   ok   $text" -ForegroundColor Green }
function Warn($text) { Write-Host "   !!   $text" -ForegroundColor Yellow }
function Info($text) { Write-Host "        $text" }

# --- adb ---
function Invoke-Adb {
    # Runs adb with the given arguments and returns everything it printed (stdout and stderr) as one string.
    $out = & $script:AdbExe @args 2>&1 | ForEach-Object { "$_" }
    return (@($out) -join "`n").Trim()
}

function Get-Shell([string]$cmd) { return (Invoke-Adb shell $cmd) }

function Find-Adb {
    $local = Join-Path $Here 'platform-tools\adb.exe'
    if (Test-Path $local) { return $local }
    $onPath = Get-Command adb -ErrorAction SilentlyContinue
    if ($onPath) { return $onPath.Source }
    return $null
}

function Save-Url([string]$url, [string]$dest) {
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
    $tmp = "$dest.part"
    try {
        Invoke-WebRequest -Uri $url -OutFile $tmp -UseBasicParsing
        Move-Item -Force $tmp $dest
        return $true
    } catch {
        Warn "Download failed: $url"
        Info $_.Exception.Message
        Remove-Item $tmp -ErrorAction SilentlyContinue
        return $false
    }
}

function Initialize-Adb {
    $script:AdbExe = Find-Adb
    if ($script:AdbExe) { return }
    Say 'adb not found'
    Info 'It comes in Google''s "platform tools" (about 7 MB). This needs an internet connection.'
    $answer = Read-Host '   Download it into this folder now? [Y/n]'
    if ($answer -match '^[nN]') { Warn 'Cannot continue without adb.'; exit 1 }
    $zip = Join-Path $Here 'platform-tools.zip'
    if (-not (Save-Url $ToolsZipUrl $zip)) { exit 1 }
    Expand-Archive -Force -Path $zip -DestinationPath $Here
    Remove-Item $zip -ErrorAction SilentlyContinue
    $script:AdbExe = Find-Adb
    if (-not $script:AdbExe) { Warn 'adb.exe was not found after unpacking.'; exit 1 }
    Ok "adb installed in $(Join-Path $Here 'platform-tools')"
}

# --- APKs ---
function Get-Apks([switch]$Force) {
    Say 'Downloading the latest Open Launcher build'
    foreach ($apk in @($ReleaseApk, $DebugApk)) {
        $name = Split-Path $apk -Leaf
        if ((Test-Path $apk) -and -not $Force) { Ok "$name already here ($((Get-Item $apk).LastWriteTime))"; continue }
        if (Save-Url "$ReleaseBase/$name" $apk) { Ok "$name ($([math]::Round((Get-Item $apk).Length / 1MB, 1)) MB)" }
    }
}

# --- Connecting ---
function Get-DeviceStates {
    # Returns objects with Serial and State ("device", "unauthorized", "offline") for each attached device
    $lines = (Invoke-Adb devices) -split "`n" | Select-Object -Skip 1
    foreach ($line in $lines) {
        if ($line -match '^\s*(\S+)\s+(\S+)\s*$') { [pscustomobject]@{ Serial = $Matches[1]; State = $Matches[2] } }
    }
}

function Connect-HeadUnit {
    Say 'Connecting to the head unit'
    Invoke-Adb start-server | Out-Null
    if ($Address) { Info (Invoke-Adb connect $Address) }

    $ready = @(Get-DeviceStates | Where-Object { $_.State -eq 'device' })
    while ($ready.Count -eq 0) {
        $unauthorized = @(Get-DeviceStates | Where-Object { $_.State -eq 'unauthorized' })
        if ($unauthorized.Count -gt 0) {
            Warn 'The head unit is asking for permission: tap "Allow" (tick "Always allow") on its screen.'
            Read-Host '   Press Enter when done'
        } else {
            Write-Host ''
            Info 'On the head unit: Settings > Developer options > Wireless debugging (turn it on).'
            Info 'Laptop and head unit must be on the same Wi-Fi (a phone hotspot works).'
            Info 'First time: tap "Pair device with pairing code" to see a pairing IP:port and a 6-digit code.'
            $pair = Read-Host '   Pairing IP:port (just Enter if this laptop is already paired, Q to quit)'
            if ($pair -match '^[qQ]$') { exit 1 }
            if ($pair) {
                $code = Read-Host '   6-digit pairing code'
                Info (Invoke-Adb pair $pair $code)
            }
            $addr = Read-Host '   IP:port on the main Wireless debugging screen (not the pairing one)'
            if ($addr) { Info (Invoke-Adb connect $addr) }
        }
        Start-Sleep -Seconds 1
        $ready = @(Get-DeviceStates | Where-Object { $_.State -eq 'device' })
    }

    $serial = $ready[0].Serial
    if ($ready.Count -gt 1) {
        Info 'More than one Android device is connected:'
        for ($i = 0; $i -lt $ready.Count; $i++) {
            $model = (& $script:AdbExe -s $ready[$i].Serial shell getprop ro.product.model 2>&1 | Out-String).Trim()
            Info "  [$($i + 1)] $($ready[$i].Serial)  $model"
        }
        $pick = Read-Host '   Which one is the head unit? (number)'
        $index = 0
        if ([int]::TryParse($pick, [ref]$index) -and $index -ge 1 -and $index -le $ready.Count) { $serial = $ready[$index - 1].Serial }
    }
    $env:ANDROID_SERIAL = $serial # every later adb call goes to this device
    Ok "Connected: $(Get-Shell 'getprop ro.product.manufacturer') $(Get-Shell 'getprop ro.product.model'), Android $(Get-Shell 'getprop ro.build.version.release') ($serial)"
}

# --- Installing and setting up ---
function Install-Apk([string]$apk) {
    $name = Split-Path $apk -Leaf
    if (-not (Test-Path $apk)) { Warn "$name is not in this folder (run: headunit-setup.cmd download)"; return $false }
    Say "Installing $name"
    $out = Invoke-Adb install -r $apk
    if ($out -match 'Success') { Ok 'Installed'; return $true }
    Info $out
    if ($out -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match') {
        Warn 'An older Open Launcher signed with a different key is on the head unit.'
        $answer = Read-Host '   Uninstall it (its settings are lost) and install again? [y/N]'
        if ($answer -match '^[yY]') {
            Info (Invoke-Adb uninstall $Pkg)
            $out = Invoke-Adb install $apk
            if ($out -match 'Success') { Ok 'Installed'; return $true }
            Info $out
        }
    } elseif ($out -match 'INSTALL_FAILED_VERSION_DOWNGRADE') {
        Warn 'The head unit already has a newer build than this file. Run "download" for the latest.'
    }
    return $false
}

function Grant-Access {
    Say 'Granting permissions'
    foreach ($perm in @('ACCESS_FINE_LOCATION', 'ACCESS_COARSE_LOCATION', 'POST_NOTIFICATIONS', 'BODY_SENSORS')) {
        $out = Get-Shell "pm grant $Pkg android.permission.$perm"
        if (-not $out) { Ok $perm }
        elseif ($perm -eq 'BODY_SENSORS') { Info "$perm not granted (optional, only for some head units' sensors)" }
        else { Warn "$perm`: $out" }
    }
    # Notification access lets the Now Playing and radio widgets read the media sessions
    $out = Get-Shell "cmd notification allow_listener $Pkg/$Pkg.service.MediaListenerService"
    if ($out) { Warn "Notification access: $out" } else { Ok 'Notification access (Now Playing, radio)' }
}

function Set-Home {
    Say 'Making Open Launcher the home app'
    $out = Get-Shell "cmd package set-home-activity $Pkg/.MainActivity"
    $homeApp = (Get-Shell 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME') -split "`n" | Select-Object -Last 1
    if ($homeApp -match [regex]::Escape($Pkg)) { Ok "Home app: $homeApp" }
    else {
        Warn "Home app is still: $homeApp"
        if ($out) { Info $out }
        Info 'Press the head unit''s Home button and pick Open Launcher, then "Always".'
    }
    Get-Shell "am start -n $Pkg/.MainActivity" | Out-Null
}

# --- Reports ---
function New-ReportFolder([string]$label) {
    $dir = Join-Path $ReportRoot ("{0}_{1}" -f (Get-Date -Format 'yyyy-MM-dd_HHmmss'), $label)
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    return $dir
}

function Save-DeviceFile([string]$remote, [string]$local) {
    # Copies a file the head unit wrote to /sdcard, then deletes it there (binary-safe, unlike > redirection on 5.1)
    Invoke-Adb pull $remote $local | Out-Null
    Get-Shell "rm -f $remote" | Out-Null
    return (Test-Path $local)
}

function Save-Screenshot([string]$dir, [string]$name = 'screen') {
    $local = Join-Path $dir "$name.png"
    Get-Shell 'screencap -p /sdcard/ol-screen.png' | Out-Null
    if (Save-DeviceFile '/sdcard/ol-screen.png' $local) { Ok "Screenshot: $local" } else { Warn 'Screenshot failed' }
}

function Save-Info([string]$dir) {
    Say 'Collecting device info'
    $version = (Get-Shell "dumpsys package $Pkg") -split "`n" | Where-Object { $_ -match 'versionName=' } | Select-Object -First 1
    $homeApp = (Get-Shell 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME') -split "`n" | Select-Object -Last 1
    $packages = (Get-Shell 'pm list packages') -split "`n" | ForEach-Object { $_ -replace '^package:', '' } | Sort-Object
    $vendor = $packages | Where-Object { $_ -match 'radio|fm|tuner|szchoiceway|fyt|microntek|mcu|canbus|carsetting|syu|autochips|ts\d' }

    $lines = @(
        "Collected:      $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')",
        "Manufacturer:   $(Get-Shell 'getprop ro.product.manufacturer')",
        "Model:          $(Get-Shell 'getprop ro.product.model')",
        "Board:          $(Get-Shell 'getprop ro.product.board')",
        "Android:        $(Get-Shell 'getprop ro.build.version.release') (SDK $(Get-Shell 'getprop ro.build.version.sdk'))",
        "Build:          $(Get-Shell 'getprop ro.build.display.id')",
        "Screen:         $((Get-Shell 'wm size') -replace "`n", '; ')",
        "Density:        $((Get-Shell 'wm density') -replace "`n", '; ')",
        "Open Launcher:  $(if ($version) { $version.Trim() } else { 'not installed' })",
        "Home app:       $homeApp",
        '',
        'Radio / vendor packages:'
    ) + ($vendor | ForEach-Object { "  $_" })

    $lines | Out-File -Encoding utf8 (Join-Path $dir 'info.txt')
    $packages | Out-File -Encoding utf8 (Join-Path $dir 'packages.txt')
    Get-Shell 'dumpsys location' | Out-File -Encoding utf8 (Join-Path $dir 'location.txt')
    $lines | ForEach-Object { Info $_ }
    Ok "Saved info.txt, packages.txt and location.txt"
}

function Save-Logs([string]$dir) {
    Say 'Saving logs'
    Get-Shell 'logcat -d -f /sdcard/ol-logcat.txt' | Out-Null
    if (Save-DeviceFile '/sdcard/ol-logcat.txt' (Join-Path $dir 'logcat.txt')) { Ok 'logcat.txt (system log)' } else { Warn 'System log failed' }
    Get-Shell 'logcat -b crash -d -f /sdcard/ol-crash.txt' | Out-Null
    if (Save-DeviceFile '/sdcard/ol-crash.txt' (Join-Path $dir 'crash-buffer.txt')) { Ok 'crash-buffer.txt (Android''s crash log)' }
    # The app's own crash log is only readable from outside with the debug build
    $crashes = Get-Shell "run-as $Pkg cat files/crashes.txt"
    if ($crashes -and $crashes -notmatch 'not debuggable|No such file|Unknown package|run-as:') {
        $crashes | Out-File -Encoding utf8 (Join-Path $dir 'app-crashes.txt')
        Ok 'app-crashes.txt (Open Launcher''s crash log)'
    } else {
        Info 'Open Launcher''s own crash log: read it in Settings > Maintenance > Crash Log (only the debug build can be read from here).'
    }
}

function Show-Folder([string]$dir) {
    Say "Report saved to $dir"
    Info 'Send me info.txt (and logcat.txt / screenshots if something went wrong).'
    try { Invoke-Item $dir } catch {}
}

# --- Main ---
if ($Command -eq 'help') { Get-Help $PSCommandPath -Detailed; exit 0 }

Initialize-Adb

switch ($Command) {
    'download' {
        Get-Apks -Force
        Say 'Done. Take this whole folder to the car.'
    }
    'connect' { Connect-HeadUnit }
    'setup' {
        if (-not (Test-Path $ReleaseApk) -or -not (Test-Path $DebugApk)) { Get-Apks }
        Connect-HeadUnit
        $installed = Install-Apk $ReleaseApk
        if (-not $installed) {
            Warn 'The optimised build did not install; trying the debug build.'
            $installed = Install-Apk $DebugApk
        }
        if (-not $installed) { Warn 'Open Launcher is not installed; fix the error above and run this again.'; exit 1 }
        Grant-Access
        Set-Home
        Start-Sleep -Seconds 3 # let the home screen draw before the screenshot
        $dir = New-ReportFolder 'setup'
        Save-Info $dir
        Save-Screenshot $dir
        Show-Folder $dir
        Say 'Setup finished. Next: Step 2 of the testing plan (back up your settings in the app).'
    }
    'info' {
        Connect-HeadUnit
        $dir = New-ReportFolder 'info'
        Save-Info $dir
        Save-Screenshot $dir
        Show-Folder $dir
    }
    'screenshot' {
        Connect-HeadUnit
        $dir = New-ReportFolder 'screenshot'
        Save-Screenshot $dir
        try { Invoke-Item $dir } catch {}
    }
    'log' {
        Connect-HeadUnit
        $dir = New-ReportFolder 'log'
        Save-Logs $dir
        Save-Screenshot $dir
        Show-Folder $dir
    }
    'debug' {
        if (-not (Test-Path $DebugApk)) { Get-Apks }
        Connect-HeadUnit
        if (Install-Apk $DebugApk) { Get-Shell "am start -n $Pkg/.MainActivity" | Out-Null }
    }
}
