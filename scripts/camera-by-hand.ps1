# Opens the example app, Notes, so its camera can be checked by hand: plug a
# camera in, press Cameras to list them, Start or stop the camera to see the
# live picture, and Take a photo to save one. Builds the portable Windows app
# from the checkout as it stands each time, and runs it without installing.
#
#   powershell -ExecutionPolicy Bypass -File scripts\camera-by-hand.ps1
#
# Settings > Privacy & security > Camera must let desktop apps use the camera.
$ErrorActionPreference = 'Stop'
$checkout = Split-Path -Parent $PSScriptRoot
$example = Join-Path $checkout 'examples\an-app-of-ones-own'
Push-Location $checkout
try {
    & (Join-Path $checkout 'gradlew.bat') -q :devtools:publishDevtools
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
