$ErrorActionPreference = 'Stop'
$adb = Join-Path $PSScriptRoot 'artifacts\android-sdk\platform-tools\adb.exe'
if (Test-Path -LiteralPath $adb) {
    & $adb -s emulator-5586 emu kill
    if ($LASTEXITCODE -ne 0) { Write-Host 'The AeroLedger emulator is already stopped.' }
}
