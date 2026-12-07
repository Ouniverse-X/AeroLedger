param([Parameter(ValueFromRemainingArguments=$true)][string[]]$Tasks)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$env:ANDROID_HOME = Join-Path $root 'artifacts\android-sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:GRADLE_USER_HOME = Join-Path $root 'artifacts\gradle-home'
$trustStore = Join-Path $root 'artifacts\java-cacerts.jks'
if (Test-Path -LiteralPath $trustStore) {
    $env:JAVA_TOOL_OPTIONS = "-Djavax.net.ssl.trustStore=$trustStore -Djavax.net.ssl.trustStorePassword=changeit -Dsun.net.client.defaultConnectTimeout=15000 -Dsun.net.client.defaultReadTimeout=20000"
}
if (!$Tasks) { $Tasks = @(':app:assembleDebug') }
Push-Location -LiteralPath $root
try {
    & (Join-Path $root 'gradlew.bat') @Tasks --console=plain --max-workers=4
    $code = $LASTEXITCODE
} finally { Pop-Location }
exit $code
