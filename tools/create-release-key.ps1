# Создаёт ключ подписи релизов «Ритма» и файл keystore.properties для Gradle.
# Запускайте один раз. Пароль вводите сами: он попадёт только в keystore.properties на этом компьютере.
#
# ВАЖНО: сделайте резервную копию папки keystore\ и файла keystore.properties (флешка, облако с паролем).
# Если ключ потерять, новые версии нельзя будет установить поверх старых — только с удалением приложения.

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$keyDir = Join-Path $root 'keystore'
$keyFile = Join-Path $keyDir 'ritm-release.jks'
$propsFile = Join-Path $root 'keystore.properties'

if (Test-Path $keyFile) {
    Write-Host "Ключ уже есть: $keyFile — ничего не делаю." -ForegroundColor Yellow
    exit 0
}

$keytool = @(
    "$env:ProgramFiles\Android\Android Studio\jbr\bin\keytool.exe",
    "$env:LOCALAPPDATA\Programs\Android Studio\jbr\bin\keytool.exe"
) | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $keytool) { $keytool = (Get-Command keytool -ErrorAction SilentlyContinue).Source }
if (-not $keytool) { throw 'Не найден keytool. Установите Android Studio.' }

function Read-Plain([string]$prompt) {
    $secure = Read-Host -Prompt $prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}

do {
    $pass = Read-Plain 'Придумайте пароль ключа (латиница и цифры, не меньше 6 символов)'
    $again = Read-Plain 'Повторите пароль'
    if ($pass.Length -lt 6) { Write-Host 'Слишком короткий.' -ForegroundColor Red }
    elseif ($pass -ne $again) { Write-Host 'Пароли не совпали.' -ForegroundColor Red }
    elseif ($pass -notmatch '^[\x21-\x7E]+$') { Write-Host 'Только латиница, цифры и знаки, без пробелов.' -ForegroundColor Red; $pass = '' }
} until ($pass.Length -ge 6 -and $pass -eq $again)
$propsPass = $pass.Replace('\', '\\')

New-Item -ItemType Directory -Force $keyDir | Out-Null
& $keytool -genkeypair -v -keystore $keyFile -alias ritm -keyalg RSA -keysize 4096 -validity 36500 `
    -storepass $pass -keypass $pass -dname 'CN=Ritm, O=nixeo, C=UA' | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'keytool завершился с ошибкой.' }

@"
# Создано tools/create-release-key.ps1. Не публикуйте и не коммитьте этот файл.
storeFile=keystore/ritm-release.jks
storePassword=$propsPass
keyAlias=ritm
keyPassword=$propsPass
"@ | Set-Content -Path $propsFile -Encoding ascii

Write-Host ''
Write-Host "Готово: $keyFile" -ForegroundColor Green
Write-Host 'Сделайте резервную копию папки keystore\ и файла keystore.properties прямо сейчас.' -ForegroundColor Yellow
