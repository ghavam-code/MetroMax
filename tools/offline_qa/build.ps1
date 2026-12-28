# Isolated test identity only. No signing material from the production pipeline.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$output = New-Item -ItemType Directory -Force (Join-Path $root 'work/brt-offline-performance-final/probe')
$env:MM_PROBE_PASSWORD = [guid]::NewGuid().ToString('N')
$env:MM_PROBE_STORE = Join-Path $output.FullName ([guid]::NewGuid().ToString('N') + '.jks')
Push-Location (Join-Path $root 'android')
try {
    & "$env:JAVA_HOME/bin/keytool.exe" -genkeypair -keystore $env:MM_PROBE_STORE -storepass:env MM_PROBE_PASSWORD -keypass:env MM_PROBE_PASSWORD -alias offlineprobe -keyalg RSA -keysize 2048 -validity 3 -dname 'CN=Local offline QA'
    if ($LASTEXITCODE) { throw 'QA keystore creation failed' }
    .\gradlew.bat --offline --max-workers=1 -I ../tools/offline_qa/qa.gradle :app:assembleUserRelease
    if ($LASTEXITCODE) { throw 'QA build failed' }
    $mapping = Join-Path $output.FullName 'outputs/mapping/userRelease/mapping.txt'
    if (!(Select-String -Quiet -SimpleMatch 'ir.metromax.online.OfflineProbe -> ir.metromax.online.OfflineProbe:' -Path $mapping)) {
        throw 'Missing instrumentation class'
    }
} finally {
    Pop-Location
    Remove-Item Env:MM_PROBE_PASSWORD,Env:MM_PROBE_STORE
}
