# CodeSentry 启动与冒烟脚本（PowerShell 5.1 兼容，纯 ASCII 注释）
param(
    [string]$DbHost = "127.0.0.1",
    [int]$DbPort = 3306,
    [string]$DbName = "codesentry",
    [string]$DbUser = "codesentry",
    [string]$DbPass = $env:DB_PASSWORD
)

$ErrorActionPreference = "Stop"
if ([string]::IsNullOrWhiteSpace($DbPass)) {
    throw "DB_PASSWORD is required. Set it in the environment or pass -DbPass."
}
$root = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $root "codesentry-bootstrap\target\codesentry-server.jar"

if (-not (Test-Path $jar)) {
    Write-Host "jar not found, building..."
    Push-Location $root
    & mvn -q -DskipTests package
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "maven build failed" }
    Pop-Location
}

$env:DB_HOST = $DbHost
$env:DB_PORT = $DbPort
$env:DB_NAME = $DbName
$env:DB_USERNAME = $DbUser
$env:DB_PASSWORD = $DbPass

Write-Host "starting CodeSentry on http://127.0.0.1:18081"
& java -jar $jar
