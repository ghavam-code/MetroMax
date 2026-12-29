# Private Debug benchmark only. No account data, upload task, production Google file or network.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$app = Join-Path $root 'android/app'
$qa = Join-Path $root 'work/release-readiness-163-qa'
$stage = Join-Path $qa 'benchmark-app'
if (-not (Test-Path -LiteralPath $stage)) {
    New-Item -ItemType Directory -Path "$stage/src" -Force | Out-Null
    foreach ($name in 'main','user','admin','debug','noFirebase','firebaseAndroidTest','androidTest','firebaseTest') {
        if (Test-Path -LiteralPath "$app/src/$name") {
            New-Item -ItemType Junction -Path "$stage/src/$name" -Target "$app/src/$name" | Out-Null
        }
    }
    Copy-Item -Recurse -LiteralPath "$app/schemas" -Destination "$stage/schemas"
    Copy-Item -Recurse -LiteralPath "$app/src/firebase" -Destination "$stage/src/firebase"
}
if (Test-Path "$stage/google-services.json") { throw 'Fixture cannot use production Firebase' }
$target = "$stage/src/firebase/java/ir/metromax/monitoring/Monitor.kt"
$source = [IO.File]::ReadAllText("$app/src/firebase/java/ir/metromax/monitoring/Monitor.kt")
function Replace-UniqueFixtureText([string]$text, [string]$anchor, [string]$replacement) {
    if ([regex]::Matches($text, [regex]::Escape($anchor)).Count -ne 1) { throw "Review fixture anchor $anchor" }
    return $text.Replace($anchor, $replacement)
}
$setup = @'
            val mode = java.io.File(app.filesDir, "qa-mode").takeIf { it.isFile }?.readText()?.trim()
            if (mode == "switch" || mode == null) {
                settings.map { it.firebaseReports }.distinctUntilChanged().collect { configure(it) }
            } else {
                check(android.os.Build.MODEL.contains("sdk"))
                perfOn = mode == "both"
                configure(mode == "crash" || perfOn)
                Log.i(TAG, "QA mode=$mode active=" + active.value + " perf=" + perfOn)
            }
'@
$source = Replace-UniqueFixtureText $source '            settings.map { it.firebaseReports }.distinctUntilChanged().collect { configure(it) }' $setup
$source = Replace-UniqueFixtureText $source 'private var installed = false' "private var installed = false`n    private var perfOn = true"
$source = Replace-UniqueFixtureText $source 'performance.isPerformanceCollectionEnabled = enable' 'performance.isPerformanceCollectionEnabled = enable && perfOn'
$source = Replace-UniqueFixtureText $source 'if (!active.value) return null' 'if (!active.value || !perfOn) return null'
[IO.File]::WriteAllText($target, $source, [Text.UTF8Encoding]::new($false))
$build = [IO.File]::ReadAllText("$app/build.gradle.kts")
$build = Replace-UniqueFixtureText $build 'if (monitoring == "check" && providers.gradleProperty("metroLocalFixture").orNull == "true")' 'if (providers.gradleProperty("metroLocalFixture").orNull == "true")'
[IO.File]::WriteAllText("$stage/build.gradle.kts", $build, [Text.UTF8Encoding]::new($false))
$env:JAVA_HOME = 'D:/DevTools/jdk-17'
Push-Location "$root/android"
try {
    foreach ($mode in 'off','check') {
        $tasks = @(':app:assembleUserDebug')
        if ($mode -eq 'check') { $tasks += ':app:assembleUserDebugAndroidTest' }
        & .\gradlew.bat --offline --max-workers=1 -I "$PSScriptRoot/benchmark.gradle" "-PmetroFirebase=$mode" -PmetroLocalFixture=true @tasks
        if ($LASTEXITCODE) { throw "Fixture failed $mode" }
        Copy-Item -LiteralPath "$stage/build/outputs/apk/user/debug/app-user-debug.apk" -Destination "$qa/bench-$mode.apk"
    }
} finally { Pop-Location }
