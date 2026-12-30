param([string]$Generations, [switch]$LiveProbe)
if ($Generations -and $LiveProbe) { throw 'Use an isolated live build or synthetic generations' }
$env:MM_LIVE_PROBE = if ($LiveProbe) { '1' } else { $null }
# Isolated test identity only. No signing material from the production pipeline.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$output = New-Item -ItemType Directory -Force (Join-Path $root 'work/brt-offline-performance-final/probe')
$env:MM_PROBE_PASSWORD = [guid]::NewGuid().ToString('N')
$env:MM_PROBE_STORE = Join-Path $output.FullName ([guid]::NewGuid().ToString('N') + '.jks')
if ($LiveProbe -or $Generations) {
    # Keep both Java and Kotlin default source roots inside an isolated app module.
    $app = Join-Path $root 'android/app'
    $stage = Join-Path $root ('work/memory-offline-final-qa/module-' + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path "$stage/src/main" -Force | Out-Null
    foreach ($rel in 'build.gradle.kts','proguard-rules.pro','src/main/AndroidManifest.xml','src/main/baseline-prof.txt') {
        Copy-Item -LiteralPath "$app/$rel" -Destination "$stage/$rel"
    }
    foreach ($rel in 'src/main/res','src/main/assets','src/user','src/release','src/noFirebase') {
        New-Item -ItemType Junction -Path "$stage/$rel" -Target "$app/$rel" | Out-Null
    }
    Copy-Item -Recurse -LiteralPath "$app/schemas" -Destination "$stage/schemas"
    Copy-Item -Recurse -LiteralPath "$app/src/main/java" -Destination "$stage/src/main/java"
    if ($LiveProbe) {
        # The guest API accepts the edition name, with the local test suffix removed just like Debug.
        $file = "$stage/src/main/java/ir/metromax/online/AppAccount.kt"
        $source = [IO.File]::ReadAllText($file)
        $field = 'BuildConfig.APPLICATION_ID.removeSuffix(".debug")'
        if ([regex]::Matches($source, [regex]::Escape($field)).Count -ne 1) { throw 'Review guest registration' }
        [IO.File]::WriteAllText($file, $source.Replace($field, 'BuildConfig.APPLICATION_ID.removeSuffix(".offlineqa")'), [Text.UTF8Encoding]::new($false))
    } else {
        $env:MM_QA_PUBLIC = (Get-Content -Raw (Join-Path $Generations 'public.hex')).Trim()
        if ($env:MM_QA_PUBLIC -notmatch '^[0-9a-f]{64}$') { throw 'Invalid fixture key' }
        $file = "$stage/src/main/java/ir/metromax/security/Signatures.kt"
        $source = [IO.File]::ReadAllText($file)
        if ([regex]::Matches($source, '[0-9a-f]{64}').Count -ne 1) { throw 'Unexpected public key declaration' }
        [IO.File]::WriteAllText($file, ($source -replace '[0-9a-f]{64}', $env:MM_QA_PUBLIC), [Text.UTF8Encoding]::new($false))
        # Kotlin IR can fail lowering the default suspend lambda when both probe and normal callers share a module.
        # Name only the unused production RPC adapter in this isolated copy. The probe passes its loopback adapter.
        $transport = "$stage/src/main/java/ir/metromax/online/OfflineDelivery.kt"
        $body = [IO.File]::ReadAllText($transport)
        $lambda = '{ ServerApi.call("verified_offline_chunk", it) }'
        $anchor = 'internal object OfflineDelivery {'
        foreach ($match in $lambda, $anchor) {
            if ([regex]::Matches($body, [regex]::Escape($match)).Count -ne 1) { throw 'Review transport declaration' }
        }
        $named = 'private suspend fun productionChunk(args: JsonObject): ServerResult<JsonElement> = ServerApi.call("verified_offline_chunk", args)'
        $body = $body.Replace($lambda, '::productionChunk').Replace($anchor, "$anchor`n    $named")
        [IO.File]::WriteAllText($transport, $body, [Text.UTF8Encoding]::new($false))
        # Inject a kill point only into the isolated copy immediately before the atomic publish.
        $reference = "$stage/src/main/java/ir/metromax/data/reference/ReferenceDatabase.kt"
        $body = [IO.File]::ReadAllText($reference)
        $publish = 'check(edit.putString(ACTIVE, name).putString(INSTALLED, version.toString()).commit())'
        if ([regex]::Matches($body, [regex]::Escape($publish)).Count -ne 1) { throw 'Review publish boundary' }
        $interrupt = 'if (java.io.File(context.filesDir, "qa-interrupt").delete()) android.os.Process.killProcess(android.os.Process.myPid())'
        [IO.File]::WriteAllText($reference, $body.Replace($publish, "$interrupt`n            $publish"), [Text.UTF8Encoding]::new($false))
        $env:MM_QA_SETS = (Resolve-Path $Generations).Path
    }
    $env:MM_QA_APP = $stage
} else { $env:MM_QA_PUBLIC = $null; $env:MM_QA_APP = $null }
Push-Location (Join-Path $root 'android')
try {
    & "$env:JAVA_HOME/bin/keytool.exe" -genkeypair -keystore $env:MM_PROBE_STORE -storepass:env MM_PROBE_PASSWORD -keypass:env MM_PROBE_PASSWORD -alias offlineprobe -keyalg RSA -keysize 2048 -validity 3 -dname 'CN=Local offline QA'
    if ($LASTEXITCODE) { throw 'QA keystore creation failed' }
    .\gradlew.bat --offline --max-workers=1 -PmetroFirebase=off "-Pkotlin.incremental=false" -I ../tools/offline_qa/qa.gradle :app:assembleUserRelease
    if ($LASTEXITCODE) { throw 'QA build failed' }
    if ($Generations) {
        $apk = Join-Path $output.FullName 'outputs/apk/user/release/app-user-release.apk'
        python -c "import sys;from pathlib import Path;sys.path.insert(0,sys.argv[1]);from run import check_apk;check_apk(Path(sys.argv[2]),Path(sys.argv[3]))" $PSScriptRoot $apk (Resolve-Path $env:MM_QA_SETS)
        if ($LASTEXITCODE) { throw 'Wrong QA verifier' }
    }
    $mapping = Join-Path $output.FullName 'outputs/mapping/userRelease/mapping.txt'
    if (!(Select-String -Quiet -SimpleMatch 'ir.metromax.online.OfflineProbe -> ir.metromax.online.OfflineProbe:' -Path $mapping)) {
        throw 'Missing instrumentation class'
    }
} finally {
    Pop-Location
    $env:MM_QA_APP = $null
    $env:MM_QA_SETS = $null
    $env:MM_LIVE_PROBE = $null
    $env:MM_QA_PUBLIC = $null
    Remove-Item Env:MM_PROBE_PASSWORD,Env:MM_PROBE_STORE
}
