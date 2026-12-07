param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$sdk = Join-Path $root 'artifacts\android-sdk'
$env:ANDROID_HOME = $sdk
$env:ANDROID_SDK_ROOT = $sdk
$env:ANDROID_AVD_HOME = Join-Path $root 'artifacts\avd'
$adb = Join-Path $sdk 'platform-tools\adb.exe'
$emulator = Join-Path $sdk 'emulator\emulator.exe'
$serial = 'emulator-5586'
$apk = Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk'
foreach ($file in @($adb, $emulator)) {
    if (!(Test-Path -LiteralPath $file)) { throw "Required file missing: $file" }
}
if (!$SkipBuild) {
    & (Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe') -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'build.ps1') ':app:assembleDebug'
    if ($LASTEXITCODE -ne 0) { throw 'APK build failed.' }
}
if (!(Test-Path -LiteralPath $apk)) { throw "Required file missing: $apk" }
& $adb start-server
$deviceList = & $adb devices
if (!($deviceList -match '^emulator-5586\s+device$')) {
    $running = Get-CimInstance Win32_Process -Filter "Name='qemu-system-x86_64.exe'" |
        Where-Object { $_.CommandLine -match 'AeroLedger_Lab_API35' }
    if (!$running) {
        Write-Host 'Starting Android emulator. The first boot may take a few minutes...'
        Start-Process -FilePath $emulator -ArgumentList @('-avd','AeroLedger_Lab_API35','-port','5586','-memory','3072','-cores','4','-gpu','swiftshader','-no-boot-anim','-no-snapshot','-no-audio','-no-metrics','-crash-report-mode','never','-timezone','Asia/Shanghai') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $root 'artifacts\logs\lab-launcher-emulator.log') -RedirectStandardError (Join-Path $root 'artifacts\logs\lab-launcher-emulator-error.log')
    }
}
$deadline = (Get-Date).AddMinutes(5)
$booted = $false
while ((Get-Date) -lt $deadline) {
    $state = & $adb devices
    if ($state -match '^emulator-5586\s+device$') {
        $boot = & $adb -s $serial shell getprop sys.boot_completed 2>$null
        if ($boot -match '1') { $booted = $true; break }
    }
    Start-Sleep -Seconds 2
}
if (!$booted) { throw 'Emulator boot timed out. See artifacts\logs\lab-launcher-emulator-error.log.' }
& $adb -s $serial shell input keyevent 82
& $adb -s $serial install -r $apk
if ($LASTEXITCODE -ne 0) { throw 'APK installation failed.' }
& $adb -s $serial shell pm grant cn.edu.buaa.ledger android.permission.POST_NOTIFICATIONS
& $adb -s $serial shell am start -W -n cn.edu.buaa.ledger/.MainActivity --es open_lab hub
if ($LASTEXITCODE -ne 0) { throw 'Application launch failed.' }
Write-Host 'AeroLedger is running in the Android emulator.' -ForegroundColor Green
Write-Host 'Run start-lab.cmd to rebuild and launch; run stop-lab.cmd to close this emulator.'
