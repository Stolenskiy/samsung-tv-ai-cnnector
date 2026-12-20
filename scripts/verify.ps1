# Full automated check: compile, all tests (fake TV, stdio integration), repo checks, jar.
# Implements: FND-BUILD-R3
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
& .\gradlew.bat build --console=plain @args
exit $LASTEXITCODE
