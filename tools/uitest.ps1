# Drives the app on a connected device by locating Compose nodes by their text.
param([switch]$Reinstall)

$adb = 'C:\Users\vovag\AppData\Local\Android\sdk\platform-tools\adb.exe'
$pkg = 'com.deepbassquest.deepbassquestgame'
$shots = Join-Path $PSScriptRoot '..\shots'
New-Item -ItemType Directory -Force -Path $shots | Out-Null

function Dump {
    # uiautomator can skip writing while animations run, so drop the old file first.
    & $adb shell rm -f /sdcard/ui.xml | Out-Null
    & $adb shell uiautomator dump /sdcard/ui.xml | Out-Null
    Remove-Item "$env:TEMP\ui.xml" -ErrorAction SilentlyContinue
    & $adb pull /sdcard/ui.xml "$env:TEMP\ui.xml" | Out-Null
    if (-not (Test-Path "$env:TEMP\ui.xml")) { return $null }
    return [xml](Get-Content "$env:TEMP\ui.xml" -Raw -Encoding UTF8)
}

function Find($text) {
    for ($try = 0; $try -lt 4; $try++) {
        $xml = Dump
        if ($xml) {
            $node = $xml.SelectNodes('//node') | Where-Object { $_.text -eq $text } | Select-Object -First 1
            if ($node -and $node.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
                return @{ X = [int](([int]$Matches[1] + [int]$Matches[3]) / 2); Y = [int](([int]$Matches[2] + [int]$Matches[4]) / 2) }
            }
        }
        Start-Sleep -Milliseconds 400
    }
    return $null
}

function TapText($text) {
    $point = Find $text
    if (-not $point) { Write-Host "NOT FOUND: $text"; return $false }
    & $adb shell input tap $point.X $point.Y | Out-Null
    Write-Host "tapped '$text' at $($point.X),$($point.Y)"
    return $true
}

function Shot($name) {
    & $adb shell screencap -p /sdcard/shot.png | Out-Null
    & $adb pull /sdcard/shot.png (Join-Path $shots "$name.png") | Out-Null
    Write-Host "shot: $name"
}

function Texts {
    $xml = Dump
    if (-not $xml) { return '<no dump>' }
    ($xml.SelectNodes('//node') | Where-Object { $_.text } | ForEach-Object { $_.text }) -join ' | '
}

& $adb shell svc power stayon true | Out-Null
& $adb shell input keyevent 224 | Out-Null
if ($Reinstall) { & $adb install -r "$PSScriptRoot\..\app\build\outputs\apk\debug\app-debug.apk" | Out-Null }
& $adb shell am force-stop $pkg
& $adb shell am start -n "$pkg/.MainActivity" | Out-Null
Start-Sleep -Seconds 4

TapText 'START EXPEDITION' | Out-Null
Start-Sleep -Milliseconds 900
TapText 'Tropical Reef' | Out-Null
Start-Sleep -Milliseconds 1200
Shot '01_fishing_idle'

TapText 'CAST LINE' | Out-Null
Start-Sleep -Milliseconds 900
Shot '02_sinking'
Write-Host "state: $(Texts)"

# Stop the hook mid-water, then wait for the bite prompt.
& $adb shell input tap 540 1500 | Out-Null
Start-Sleep -Milliseconds 500
Shot '03_waiting'

for ($i = 0; $i -lt 30; $i++) {
    $state = Texts
    if ($state -match 'TAP TO HOOK IT') {
        Shot '04_bite'
        & $adb shell input tap 540 1500 | Out-Null
        break
    }
    Start-Sleep -Milliseconds 200
}

Start-Sleep -Milliseconds 400
Shot '05_fight'
Write-Host "state: $(Texts)"

# Hold to reel; the bar rises while pressed and sinks when released.
$job = Start-Job -ScriptBlock { param($adb) & $adb shell input touchscreen swipe 540 1500 540 1500 9000 } -ArgumentList $adb
Start-Sleep -Milliseconds 1800
Shot '06_reeling'
Wait-Job $job -Timeout 20 | Out-Null
Remove-Job $job -Force
Start-Sleep -Milliseconds 600
Shot '07_after_fight'
Write-Host "state: $(Texts)"
