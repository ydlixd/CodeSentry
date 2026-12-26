# CodeSentry frontend dev server (ASCII comments only)
$ErrorActionPreference = "Stop"
$web = Join-Path (Split-Path -Parent $PSScriptRoot) "web"

if (-not (Test-Path (Join-Path $web "node_modules"))) {
    Write-Host "installing dependencies..."
    Push-Location $web
    & npm ci --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "npm ci failed" }
    Pop-Location
}

Push-Location $web
Write-Host "starting vite dev server on http://127.0.0.1:5173"
& npm run dev
Pop-Location
