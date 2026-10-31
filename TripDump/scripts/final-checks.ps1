# Run from a PowerShell terminal after stopping TripDump with Ctrl+C.
# No source code, user data, git branches or secrets are deleted.
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
Write-Host 'TripDump: stopping Gradle daemons and cleaning GENERATED build files...' -ForegroundColor Cyan
& .\gradlew.bat --stop
if ($LASTEXITCODE -ne 0) { throw 'Gradle stop failed' }
if (Test-Path .\build) { Remove-Item -LiteralPath .\build -Recurse -Force }
Write-Host 'Running standard Java tests...' -ForegroundColor Cyan
& .\gradlew.bat test --console=plain
if ($LASTEXITCODE -ne 0) { throw 'Standard Java tests failed. Do not commit.' }
Write-Host 'Running FULL isolated workload benchmark (20 users, 100 trips, 10,000 activities)...' -ForegroundColor Cyan
& .\gradlew.bat nfrFullTest --console=plain
if ($LASTEXITCODE -ne 0) { throw 'Full NFR benchmark failed. Do not claim compliance.' }
if (Get-Command node -ErrorAction SilentlyContinue) {
    Write-Host 'Running existing JavaScript tests...' -ForegroundColor Cyan
    & node --test .\src\test\js\calendar.test.cjs .\src\test\js\trip-experience.test.cjs
    if ($LASTEXITCODE -ne 0) { throw 'JavaScript tests failed' }
} else { Write-Warning 'Node.js is unavailable; JavaScript tests were not run.' }
Write-Host 'Checking Git whitespace errors...' -ForegroundColor Cyan
& git -c core.whitespace=cr-at-eol diff --check
if ($LASTEXITCODE -ne 0) { throw 'Git diff has whitespace errors' }
Write-Host 'Automated checks completed. Review the benchmark p95 results above and browser checklist before sign-off.' -ForegroundColor Green
