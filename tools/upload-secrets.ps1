# Один раз переносит ключ подписи и ключ Lapka в секреты GitHub, чтобы выпускать версии без компьютера:
#   powershell -ExecutionPolicy Bypass -File .\tools\upload-secrets.ps1
# Значения на экран не выводятся. Доступны только выпуску из main (окружение release).
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
$repo = 'n1xeooo/ritm'
if (Test-Path "$env:ProgramFiles\GitHub CLI") { $env:PATH = "$env:ProgramFiles\GitHub CLI;$env:PATH" }

$propsPath = (Resolve-Path 'keystore.properties').Path
$line = Get-Content $propsPath | Where-Object { $_ -match '^\s*storeFile\s*=' } | Select-Object -First 1
if (-not $line) { throw 'В keystore.properties нет storeFile.' }
# В файле .properties обратная косая и двоеточие могут быть экранированы.
$store = ($line -split '=', 2)[1].Trim() -replace '\\(.)', '$1'
$jks = (Resolve-Path $store).Path
$lapka = Get-Content 'local.properties' | Where-Object { $_ -match '^\s*lapka\.api\.key\s*=' } | Select-Object -First 1
if (-not $lapka) { throw 'В local.properties нет lapka.api.key.' }

function Send-Secret([string]$name, [string]$value) {
    $value | gh secret set $name --repo $repo --env release
    if ($LASTEXITCODE -ne 0) { throw "Не удалось сохранить $name" }
}
Send-Secret 'KEYSTORE_BASE64' ([Convert]::ToBase64String([IO.File]::ReadAllBytes($jks)))
Send-Secret 'KEYSTORE_PROPERTIES_BASE64' ([Convert]::ToBase64String([IO.File]::ReadAllBytes($propsPath)))
Send-Secret 'LAPKA_API_KEY' (($lapka -split '=', 2)[1].Trim())
$alarm = Get-Content 'local.properties' | Where-Object { $_ -match '^\s*alarm\.api\.key\s*=\s*\S' } | Select-Object -First 1
if ($alarm) { Send-Secret 'ALARM_API_KEY' (($alarm -split '=', 2)[1].Trim()) }
Write-Host 'Готово: ключи сохранены в секретах GitHub.' -ForegroundColor Green
