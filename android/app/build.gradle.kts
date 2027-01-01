import java.time.LocalDate
import java.time.ZoneId

buildscript {
    if (providers.gradleProperty("metroFirebase").orNull == "enabled") {
        repositories {
            mavenCentral()
            maven("https://maven.aliyun.com/repository/google")
            google()
        }
        dependencies {
            classpath("com.google.gms:google-services:4.4.4")
            classpath("com.google.firebase:firebase-crashlytics-gradle:3.0.8")
        }
    }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// The offline QA module explicitly selects off and has no client configuration.
val monitoring = providers.gradleProperty("metroFirebase").orElse("off").get()
require(monitoring in setOf("off", "check", "enabled"))
if (monitoring == "enabled") {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
    require(file("google-services.json").isFile) { "Firebase enabled requires app/google-services.json" }

}

val expiresOn = "2027-03-04"
val expiresAt =
    LocalDate.parse(expiresOn).atStartOfDay(ZoneId.of("Asia/Tehran")).toInstant().toEpochMilli()

val releaseSigner = providers.gradleProperty("metromaxReleaseSignerSha256")
    .orElse("5D:80:64:E5:8D:27:C3:BE:81:60:51:EF:66:4C:52:68:63:BC:78:0B:82:6A:2C:18:BD:2A:20:19:1C:9C:E6:9B")
    .map { it.trim().replace(":", "") }

val productionSupabaseHost = "dhdfumrmiymbyfdnlois.supabase.co"
android {
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
    val monitorSource = if (monitoring == "off") "noFirebase" else "firebase"
    sourceSets.getByName("main").kotlin.directories.add("src/$monitorSource/java")
    if (monitoring != "off") {
        sourceSets.getByName("test").kotlin.directories.add("src/firebaseTest/java")
        if (monitoring == "check") {
            sourceSets.getByName("androidTest").kotlin.directories.add("src/firebaseAndroidTest/java")
            // Only a disposable, offline Debug emulator may use these non-routable test values.
            if (providers.gradleProperty("metroLocalFixture").orNull == "true") {
                defaultConfig {
                    resValue("string", "google_app_id", "1:000000000000:android:0000000000000000")
                    resValue("string", "google_api_key", "A" + "0".repeat(38))
                    resValue("string", "project_id", "metro-local-fixture")
                    resValue("string", "com.google.firebase.crashlytics.mapping_file_id", "offline-test")
                }
            }
        }
        sourceSets.getByName("main").res.directories.add("src/firebase/res")
        listOf("debug", "release").forEach {
            sourceSets.getByName(it).manifest.srcFile("src/firebase/AndroidManifest.xml")
        }
    }
    namespace = "ir.metromax"
    compileSdk = libs.versions.compileSdk.get().toInt()

    // Native libraries compressed in the APK (SQLCipher's are ~6 MB each uncompressed): a much smaller download.
    packaging {
        jniLibs { useLegacyPackaging = true }
        dex { useLegacyPackaging = true }
    }

    defaultConfig {
        applicationId = "ir.metromax"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 177
        versionName = "1.1.173"
        // SQLCipher brings a native library per ABI: phones (arm) and the x86_64 emulator; no 32-bit x86 phones exist.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        // Instrumented layout audit (src/androidTest): every screen at small to huge font sizes and narrow screens.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // MetroMax's own account server (OTP, Shahkar through a licensed provider). Empty = no server yet:
        // the profile says so instead of pretending. Set to the https address once the server is up.
        buildConfigField("String", "ACCOUNT_API_URL", "\"\"")
        // Every published version stops working on this day (Tehran time) until the person installs a newer one.
        // Set it with each release; the build fails when it is already past.
        buildConfigField("long", "EXPIRES_AT_MS", "${expiresAt}L")
        // Where the app looks for a newer version (a JSON file, see update/AppUpdate.kt). Empty = no server yet.
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"\"")
        // Online API: custom domain first (ONLINE_PRIMARY_URL), then the same Supabase project as fallback.
        // The publishable key is meant to be in apps: it can only do what RLS allows. The DB password never goes here.
        val publicKey = "\"sb_publishable_9Ql9D18qwJmA22116MkV7A_9LzrLKtn\""
        buildConfigField("String", "ONLINE_PRIMARY_URL", "\"https://online.metromaxiran.ir\"")
        for (prefix in listOf("ACCOUNT_DB", "SUPABASE")) {
            buildConfigField("String", "${prefix}_URL", "\"https://$productionSupabaseHost\"")
            buildConfigField("String", "${prefix}_KEY", publicKey)
        }
        // SHA-256 of the certificate the published APKs are signed with: a copy signed by anyone else refuses to run.
        buildConfigField("String", "SIGNER_SHA256", "\"\"")
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Debug shares the live synchronization policy with Release.
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // Two editions from one code base: "admin" (مترومکس مدیریت) records data and has the survey and admin
    // sections; "user" (مترومکس) is for passengers. Both install side by side.
    if (monitoring == "check" && providers.gradleProperty("metroLocalFixture").orNull == "true") {
        productFlavors.configureEach {
            sourceSets.maybeCreate(name).manifest.srcFile("src/firebaseAndroidTest/AndroidManifest.xml")
        }
    }
    flavorDimensions += "edition"
    productFlavors {
        create("admin") {
            dimension = "edition"
            applicationIdSuffix = ".admin"
            buildConfigField("boolean", "ADMIN_EDITION", "true")
            // The admin edition never refuses a device (security/IntegrityPolicy), whatever these say.
            buildConfigField("boolean", "BLOCK_ROOT", "false")
            buildConfigField("boolean", "BLOCK_DEBUGGER", "false")
            buildConfigField("boolean", "BLOCK_EMULATOR", "false")
            buildConfigField("boolean", "BLOCK_DEVELOPER_MODE", "false")

        }
        create("user") {
            dimension = "edition"
            buildConfigField("boolean", "ADMIN_EDITION", "false")
            // DeviceIntegrity applies these checks only to non-debug builds.
            buildConfigField("boolean", "BLOCK_ROOT", "false")
            buildConfigField("boolean", "BLOCK_DEBUGGER", "false")
            buildConfigField("boolean", "BLOCK_EMULATOR", "false")
            buildConfigField("boolean", "BLOCK_DEVELOPER_MODE", "false")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Newer java.* APIs on older phones.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    // The publisher and JVM replay tests use the PC copy. A fresh phone receives signed rows after account verification.
    androidResources {
        ignoreAssetsPatterns.add("metro.db")
    }
}

// Use the checked-in reference for offline development; metro.db itself is ignored in every APK.
abstract class PrepareDebugReference : DefaultTask() {
    @get:InputFile
    abstract val database: RegularFileProperty
    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun copyReference() {
        database.get().asFile.copyTo(
            assets.file("database/debug-reference.db").get().asFile,
            overwrite = true
        )
    }
}

val prepareDebugReference = tasks.register<PrepareDebugReference>("prepareDebugReference") {
    database.set(layout.projectDirectory.file("src/main/assets/database/metro.db"))
    assets.set(layout.buildDirectory.dir("generated/debug-reference/assets"))
}

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            prepareDebugReference,
            PrepareDebugReference::assets
        )
    }
    // A dependency/size check must never produce a publishable unconfigured release.
    if (monitoring == "check") beforeVariants(selector().withBuildType("release")) { it.enable = false }
    onVariants(selector().withBuildType("release")) { variant ->
        // Release provisions the signed reference on first activation. Keep development assets in Debug only.
        variant.androidResources.ignoreAssetsPatterns.addAll(
            "metro.meta.json", "station_search_aliases.csv", "brt_legacy_ids.csv",
            "brt_transfers.csv", "brt_platforms.csv", "attractions.json", "stories.json", "*.bin"
        )
        val fingerprint = releaseSigner.get()
        require(fingerprint.matches(Regex("[0-9a-fA-F]{64}"))) { "Set a valid metromaxReleaseSignerSha256." }
        variant.buildConfigFields?.put(
            "SIGNER_SHA256", com.android.build.api.variant.BuildConfigField(
                "String", "\"$fingerprint\"", null,
            )
        )
        val validateExpiry =
            tasks.register("validate${variant.name.replaceFirstChar(Char::uppercaseChar)}Expiry") {
                val expiry = expiresAt
                doLast { require(expiry > System.currentTimeMillis()) { "Update expiresOn before building a release." } }
            }
        tasks.matching { it.name == "generate${variant.name.replaceFirstChar(Char::uppercaseChar)}BuildConfig" }
            .configureEach {
                dependsOn(validateExpiry)
            }
    }
}

tasks.withType<Test>().configureEach {
    // Replay tests find recorded rides and the reference DB relative to the repository.
    systemProperty("metromax.repo", rootProject.projectDir.parentFile.absolutePath)
    // RideReplayTest: -Dmetromax.ride=<exported ride.json> replays that one file.
    System.getProperty("metromax.ride")?.let { systemProperty("metromax.ride", it) }
    for (key in listOf(
        "metromax.db",
        "metromax.rides",
        "metromax.report",
        "metromax.flips"
    )) System.getProperty(key)?.let { systemProperty(key, it) }
}

room {
    // Room's schema JSON is also the input of tools/metro_tools/app_export.py.
    schemaDirectory("$projectDir/schemas")
}

val mappingRequest = providers.gradleProperty("metroUploadMapping").orNull
require(mappingRequest == null || (monitoring == "enabled" &&
    mappingRequest == android.defaultConfig.versionCode.toString())) {
    "Mapping upload requires enabled Firebase and the current versionCode " + android.defaultConfig.versionCode
}
tasks.matching { it.name.startsWith("uploadCrashlytics") }.configureEach {
    enabled = mappingRequest != null && name in setOf(
        "uploadCrashlyticsMappingFileUserRelease", "uploadCrashlyticsMappingFileAdminRelease"
    )
}

dependencies {
    if (monitoring != "off") {
        implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
        implementation("com.google.firebase:firebase-crashlytics")
        implementation("com.google.firebase:firebase-perf")
    }
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.sqlcipher.android)
    implementation(libs.tink.android)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    // Background jobs that are not the 3-second ride loop: uploading the recorded data, refreshing the online data.
    implementation(libs.androidx.work.runtime)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    // The one-tap "turn on location" dialog of Google Play services (a phone without them gets the settings screen).
    implementation(libs.play.services.location)

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Replay tests read the prepackaged reference DB directly.
    testImplementation(libs.sqlite.jdbc)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
