$ErrorActionPreference = 'Stop'
$checkout = Split-Path -Parent $PSScriptRoot
$example = Join-Path $checkout 'examples\an-app-of-ones-own'
Push-Location $checkout
try {
    & (Join-Path $checkout 'gradlew.bat') -q publishJebol
    if ($LASTEXITCODE -ne 0) { throw "publishing JEBOL failed" }
    & (Join-Path $checkout 'gradlew.bat') -q -p tools publishDevtools
    if ($LASTEXITCODE -ne 0) { throw "publishing JEBOL's devtools failed" }
} finally {
    Pop-Location
}
Push-Location $example
try {
    & (Join-Path $checkout 'gradlew.bat') -q packageWindows
    if ($LASTEXITCODE -ne 0) { throw "packaging Notes failed" }
} finally {
    Pop-Location
}
Write-Output 'Notes is open; close its window to finish.'
Start-Process -Wait (Join-Path $example 'build\jebol\windows\package\Notes\Notes.exe')
