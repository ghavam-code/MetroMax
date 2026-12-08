import java.time.LocalDate
import java.time.ZoneId
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
    namespace = "ir.metromax"
    compileSdk = libs.versions.compileSdk.get().toInt()

    // Native libraries compressed in the APK (SQLCipher's are ~6 MB each uncompressed): a much smaller download.
    packaging { jniLibs { useLegacyPackaging = true } }

    defaultConfig {
        applicationId = "ir.metromax"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 115
        versionName = "1.1.109"
        // SQLCipher brings a native library per ABI: phones (arm) and the x86_64 emulator; no 32-bit x86 phones exist.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        // Instrumented layout audit (src/androidTest): every screen at small to huge font sizes and narrow screens.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // MetroMax's own account server (OTP, Shahkar through a licensed provider). Empty = no server yet:
        // the profile says so instead of pretending. Set to the https address once the server is up.
        buildConfigField("String", "ACCOUNT_API_URL", "\"\"")
        // Every published version stops working on this day (Tehran time) until the person installs a newer one.
        // Set it with each release; the build fails when it is already past.
        val expiresOn = "2027-03-04"
        val expiresAt = LocalDate.parse(expiresOn).atStartOfDay(ZoneId.of("Asia/Tehran")).toInstant().toEpochMilli()
        require(expiresAt > System.currentTimeMillis()) { "expiresOn ($expiresOn) is in the past: set the expiry of this version" }
        buildConfigField("long", "EXPIRES_AT_MS", "${expiresAt}L")
        // Where the app looks for a newer version (a JSON file, see update/AppUpdate.kt). Empty = no server yet.
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"\"")
        // The online database (Supabase). The publishable key is meant to be in apps: it can only do what the row level
        // security of each table allows (read the metro data, add uploads). The database password never goes here.
        buildConfigField("String", "SUPABASE_URL", "\"https://dhdfumrmiymbyfdnlois.supabase.co\"")
        buildConfigField("String", "SUPABASE_KEY", "\"sb_publishable_9Ql9D18qwJmA22116MkV7A_9LzrLKtn\"")
        // SHA-256 of the certificate the published APKs are signed with: a copy signed by anyone else refuses to run.
        // Now the debug key of the build PC (dist/ APKs are signed with it); replace with the release key's when there is one.
        buildConfigField("String", "SIGNER_SHA256", "\"D2:58:E4:09:10:2A:85:4F:80:40:22:69:26:D2:1D:C1:E5:64:9F:62:69:A1:A5:63:50:04:34:D4:80:DF:C9:F7\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Release as users get it (R8, not debuggable), signed with the debug key only so it
        // installs on the test phone for measuring. Never published.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    // Two editions from one code base: "admin" (مترومکس مدیریت) records data and has the survey and admin
    // sections; "user" (مترومکس) is for passengers. Both install side by side.
    flavorDimensions += "edition"
    productFlavors {
        create("admin") {
            dimension = "edition"
            applicationIdSuffix = ".admin"
            resValue("string", "app_name", "مترومکس مدیریت")
            buildConfigField("boolean", "ADMIN_EDITION", "true")
            // The admin edition never refuses a device (security/IntegrityPolicy), whatever these say.
            buildConfigField("boolean", "BLOCK_ROOT", "false")
            buildConfigField("boolean", "BLOCK_DEBUGGER", "false")
            buildConfigField("boolean", "BLOCK_EMULATOR", "false")
            buildConfigField("boolean", "BLOCK_DEVELOPER_MODE", "false")
            // This APK contains the owner's account and must never be given to anyone.
            val adminCredentials = Properties()
            val credentialsFile = rootProject.projectDir.resolve("admin-credentials.properties")
            if (credentialsFile.exists()) {
                credentialsFile.inputStream().use { adminCredentials.load(it) }
            }
            /** Escapes local credentials as Java string literals for this edition's BuildConfig only. */
            fun credentialLiteral(key: String): String {
                val value = adminCredentials.getProperty(key, "")
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\r", "\\r")
                    .replace("\n", "\\n")
                    .replace("\t", "\\t")
                return "\"$value\""
            }
            buildConfigField("String", "ADMIN_EMAIL", credentialLiteral("email"))
            buildConfigField("String", "ADMIN_PASSWORD", credentialLiteral("password"))
        }
        create("user") {
            dimension = "edition"
            resValue("string", "app_name", "مترومکس")
            buildConfigField("boolean", "ADMIN_EDITION", "false")
            // Devices this edition refuses to run on (security/DeviceIntegrity). All false while testing: turn them
            // to true for the published release. Each is one check: root, debugger and hooking tools, emulator,
            // developer options / USB debugging on. While one is false nothing is read from the phone for it.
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

    // The prepackaged reference DB must not be compressed so Room can copy it quickly.
    androidResources {
        noCompress += "db"
    }
}

tasks.withType<Test>().configureEach {
    // Replay tests find recorded rides and the reference DB relative to the repository.
    systemProperty("metromax.repo", rootProject.projectDir.parentFile.absolutePath)
    // RideReplayTest: -Dmetromax.ride=<exported ride.json> replays that one file.
    System.getProperty("metromax.ride")?.let { systemProperty("metromax.ride", it) }
    for (key in listOf("metromax.db", "metromax.rides", "metromax.report", "metromax.flips")) System.getProperty(key)?.let { systemProperty(key, it) }
}

room {
    // Room's schema JSON is also the input of tools/metro_tools/app_export.py.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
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
