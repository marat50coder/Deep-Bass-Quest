# Test helper: taps UI elements by their on-screen label instead of blind coordinates.
param([string[]]$Labels, [switch]$Dump)

$adb = 'C:\Users\vovag\AppData\Local\Android\sdk\platform-tools\adb.exe'

function Get-Center([string]$label) {
    & $adb shell uiautomator dump /sdcard/w.xml | Out-Null
    $xml = & $adb shell cat /sdcard/w.xml
    foreach ($m in [regex]::Matches($xml, 'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')) {
        if ($m.Groups[1].Value -eq $label) {
            $x = ([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2
            $y = ([int]$m.Groups[3].Value + [int]$m.Groups[5].Value) / 2
            return @($x, $y)
        }
    }
    return $null
}

if ($Dump) {
    & $adb shell uiautomator dump /sdcard/w.xml | Out-Null
    $xml = & $adb shell cat /sdcard/w.xml
    [regex]::Matches($xml, 'text="([^"]+)"[^>]*bounds="(\[\d+,\d+\]\[\d+,\d+\])"') |
        ForEach-Object { "{0,-28} {1}" -f $_.Groups[1].Value, $_.Groups[2].Value }
    return
}

foreach ($label in $Labels) {
    $point = Get-Center $label
    if ($null -eq $point) {
        Write-Output "MISS: $label"
    } else {
        Write-Output ("TAP: {0} at {1},{2}" -f $label, $point[0], $point[1])
        & $adb shell input tap $point[0] $point[1]
        Start-Sleep -Milliseconds 700
    }
}
