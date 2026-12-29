# Выпуск новой версии «Ритма» одной командой:
#   .\tools\release.ps1 -Version 1.2.0 -Notes "Сравнение графиков; понятная история изменений"
#
# Что делает:
#   1. Проверяет: чистое рабочее дерево, ветка main, есть ключ подписи, gh вошёл в GitHub, версия новее текущей.
#   2. Ставит версию в app/build.gradle.kts, гоняет тесты и собирает подписанный APK.
#   3. Коммитит «Версія X.Y.Z», ставит тег vX.Y.Z, отправляет main и тег на GitHub.
#   4. Создаёт релиз на GitHub с APK и описанием — приложения у людей увидят его сами.
#
# Нужно один раз: .\tools\create-release-key.ps1 и gh auth login.

param(
    [Parameter(Mandatory = $true)][string]$Version,
    [string]$Notes = '',
    [string]$NotesFile = ''
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Fail([string]$msg) { Write-Host "✗ $msg" -ForegroundColor Red; exit 1 }
function Step([string]$msg) { Write-Host "→ $msg" -ForegroundColor Cyan }

# Инструменты: git, gh и Java из Android Studio — даже если PATH ещё не обновился после установки.
foreach ($d in @("$env:ProgramFiles\Git\cmd", "$env:ProgramFiles\GitHub CLI")) {
    if ((Test-Path $d) -and ($env:PATH -notlike "*$d*")) { $env:PATH = "$d;$env:PATH" }
}
if (-not $env:JAVA_HOME) {
    $env:JAVA_HOME = @("$env:ProgramFiles\Android\Android Studio\jbr", "$env:LOCALAPPDATA\Programs\Android Studio\jbr") |
        Where-Object { Test-Path $_ } | Select-Object -First 1
}
if (-not (Get-Command git -ErrorAction SilentlyContinue)) { Fail 'Не найден git.' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { Fail 'Не найден gh: winget install GitHub.cli' }

# --- Проверки до каких-либо изменений ---
if ($Version -notmatch '^\d{1,2}\.\d{1,2}\.\d{1,2}[a-i]?$') { Fail "Версия должна быть вида 1.2.0 или 1.2.0a (каждая часть 0–99), а не «$Version»." }
# «1.3.2a» → 1.3.2.1: буква — исправленный выпуск. Тег числовой (v1.3.2.1), чтобы его поняли старые версии приложения.
function ConvertTo-NumVersion([string]$v) {
    if ($v -match '^(\d+\.\d+\.\d+)([a-i])$') { return "$($Matches[1]).$([int][char]$Matches[2] - [int][char]'a' + 1)" }
    return $v
}
$tagVersion = ConvertTo-NumVersion $Version

$gradleFile = 'app\build.gradle.kts'
$gradle = Get-Content $gradleFile -Raw -Encoding UTF8
$m = [regex]::Match($gradle, 'val appVersionName = "(\d+\.\d+\.\d+[a-i]?)"')
if (-not $m.Success) { Fail "Не нашёл appVersionName в $gradleFile." }
$current = $m.Groups[1].Value
if ([version]$tagVersion -le [version](ConvertTo-NumVersion $current)) { Fail "Версия $Version не новее текущей $current." }

if ((git branch --show-current) -ne 'main') { Fail 'Выпуск делается из ветки main.' }
if (git status --porcelain) { Fail 'Есть незакоммиченные изменения — сначала закоммитьте или уберите их.' }
if (git tag --list "v$tagVersion") { Fail "Тег v$tagVersion уже есть." }
if (-not (Test-Path 'keystore.properties')) { Fail 'Нет ключа подписи: сначала .\tools\create-release-key.ps1' }
# В Windows PowerShell перехват stderr внешней программы при Stop превращается в исключение — временно Continue.
$ErrorActionPreference = 'Continue'
gh auth status 2>&1 | Out-Null
$ghOk = $LASTEXITCODE -eq 0
$ErrorActionPreference = 'Stop'
if (-not $ghOk) { Fail 'gh не вошёл в GitHub: выполните gh auth login' }

if ($NotesFile) { $Notes = Get-Content $NotesFile -Raw -Encoding UTF8 }
if (-not $Notes.Trim()) { $Notes = Read-Host 'Что нового в этой версии (одной-двумя фразами)' }
if (-not $Notes.Trim()) { Fail 'Нужно описание: оно показывается людям в приложении.' }

# --- Версия, тесты, сборка ---
Step "Версия $current → $Version"
$gradle = $gradle.Replace("val appVersionName = `"$current`"", "val appVersionName = `"$Version`"")
[IO.File]::WriteAllText((Join-Path $root $gradleFile), $gradle, (New-Object Text.UTF8Encoding $false))

try {
    Step 'Тесты и подписанная сборка'
    & .\gradlew.bat testDebugUnitTest assembleRelease --console=plain -q
    if ($LASTEXITCODE -ne 0) { throw 'Сборка или тесты не прошли.' }
    $apk = 'app\build\outputs\apk\release\app-release.apk'
    if (-not (Test-Path $apk)) { throw 'Подписанный APK не собрался (проверьте keystore.properties).' }
} catch {
    git checkout -- $gradleFile
    Fail $_
}

# --- Проверка запуска: релиз собирается иначе, чем debug, и может падать там, где debug работает ---
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$emulator = $null
if (Test-Path $adb) {
    $emulator = (& $adb devices) | Where-Object { $_ -match '^(emulator-\d+)\s+device$' } |
        ForEach-Object { $Matches[1] } | Select-Object -First 1
}
if ($emulator) {
    # Только эмулятор: на подключённом телефоне удаление стёрло бы ваши настройки.
    Step "Проверка запуска на $emulator (чистая установка)"
    $ErrorActionPreference = 'Continue'
    & $adb -s $emulator uninstall com.nixeo.ritm 2>&1 | Out-Null
    $installOut = & $adb -s $emulator install $apk 2>&1
    & $adb -s $emulator logcat -c 2>&1 | Out-Null
    & $adb -s $emulator shell monkey -p com.nixeo.ritm -c android.intent.category.LAUNCHER 1 2>&1 | Out-Null
    Start-Sleep -Seconds 8
    $alive = & $adb -s $emulator shell pidof com.nixeo.ritm 2>&1
    $crash = (& $adb -s $emulator logcat -d -s AndroidRuntime:E 2>&1) -join "`n"
    $ErrorActionPreference = 'Stop'
    if (($installOut -join ' ') -notmatch 'Success' -or -not $alive -or $crash -match 'FATAL EXCEPTION') {
        git checkout -- $gradleFile
        Write-Host $crash
        Fail 'Релизный APK не запустился на эмуляторе — выпуск остановлен, версия откатена.'
    }
    Step 'Приложение запустилось без ошибок'
} else {
    Write-Host '! Эмулятор не запущен — запуск релизного APK не проверен. Лучше запустить эмулятор и повторить.' -ForegroundColor Yellow
}

$outDir = 'build\release'
New-Item -ItemType Directory -Force $outDir | Out-Null
$named = Join-Path $outDir "ritm-$Version.apk"
Copy-Item $apk $named -Force
$sizeMb = '{0:N1}' -f ((Get-Item $named).Length / 1MB)
Step "APK: $named ($sizeMb МБ)"

# --- Git и релиз ---
Step 'Коммит, тег и отправка на GitHub'
git commit -q -am "Версія $Version"
git tag -a "v$tagVersion" -m "Ритм $Version"
git push -q origin main
if ($LASTEXITCODE -ne 0) { Fail 'Не удалось отправить main. Коммит и тег созданы локально — повторите git push origin main --follow-tags.' }
git push -q origin "v$tagVersion"

Step 'Релиз на GitHub'
$notesPath = Join-Path $env:TEMP "ritm-notes-$Version.md"
[IO.File]::WriteAllText($notesPath, $Notes.Trim(), (New-Object Text.UTF8Encoding $false))
gh release create "v$tagVersion" $named --title "Ритм $Version" --notes-file $notesPath --latest
$code = $LASTEXITCODE
Remove-Item $notesPath -ErrorAction SilentlyContinue
if ($code -ne 0) { Fail "Тег v$tagVersion отправлен, но релиз не создан. Повторите: gh release create v$tagVersion $named --title `"Ритм $Version`" --notes `"...`"" }

Write-Host ''
Write-Host "✓ Ритм $Version опубликован. Приложения предложат обновиться при следующем запуске." -ForegroundColor Green
