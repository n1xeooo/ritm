param([string]$Steps)
# Пример: .\tools\emu-walk.ps1 "start;tap:540,2230;sleep:1500;shot:settings"  (снимки — в build\emu)
# Проход по приложению: шаги через ";" — text:<надпись> | tap:x,y | back | swipe | shot:<имя> | sleep:ms | start
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$dir = Join-Path $PSScriptRoot "..\build\emu"; New-Item -ItemType Directory -Force $dir | Out-Null
function Find-Text([string]$t) {
    & $adb shell uiautomator dump /sdcard/u.xml | Out-Null
    $x = (& $adb shell cat /sdcard/u.xml) -join ''
    $esc = [regex]::Escape($t)
    $m = [regex]::Match($x, "(text|content-desc)=""[^""]*$esc[^""]*""[^>]*bounds=""\[(\d+),(\d+)\]\[(\d+),(\d+)\]""")
    if (-not $m.Success) { return $null }
    return @((([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2), (([int]$m.Groups[3].Value + [int]$m.Groups[5].Value) / 2))
}
foreach ($s in ($Steps -split ';' | Where-Object { $_ })) {
    $k, $a = $s -split ':', 2
    switch ($k) {
        'text' {
            $p = Find-Text $a
            if ($p -eq $null) { "MISS: $a" } else { & $adb shell input tap $p[0] $p[1]; "ok: $a" }
        }
        'tap'   { $p = $a -split ','; & $adb shell input tap $p[0] $p[1] }
        'back'  { & $adb shell input keyevent 4 }
        'swipe' { & $adb shell input swipe 540 1800 540 700 300 }
        'swipeup' { & $adb shell input swipe 540 700 540 1800 300 }
        'sleep' { Start-Sleep -Milliseconds ([int]$a) }
        'start' { & $adb shell am force-stop com.nixeo.ritm; & $adb shell monkey -p com.nixeo.ritm -c android.intent.category.LAUNCHER 1 | Out-Null; Start-Sleep 5 }
        'shot'  { & $adb shell screencap -p /sdcard/s.png; & $adb pull /sdcard/s.png "$dir\$a.png" | Out-Null; "shot $a" }
    }
    Start-Sleep -Milliseconds 900
}
