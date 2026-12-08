plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace  = "com.openlauncher.app"
    compileSdk {
        version = release(36) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId  = "com.openlauncher.app"
        minSdk         = 21
        targetSdk      = 36
        // Android refuses to install a lower versionCode over a higher one, so CI sets VERSION_CODE to the minutes since
        // 2026-01-01 UTC: it rises with every build from any workflow, including a rollback rebuild of an older commit,
        // which must install over newer builds without an uninstall (that would wipe settings and the trip).
        // versionName says which build it is in Settings; the stable workflow sets BUILD_COMMIT / BUILD_LABEL when it
        // rebuilds an older commit.
        val ciRun = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
        val ciSha = (System.getenv("BUILD_COMMIT") ?: System.getenv("GITHUB_SHA"))?.take(7)
        val label = System.getenv("BUILD_LABEL") ?: "trip.$ciRun"
        versionCode    = System.getenv("VERSION_CODE")?.toIntOrNull() ?: if (ciRun != null) 1000 + ciRun else 6
        versionName    = if (ciRun != null) "0.0.5-$label ($ciSha)" else "0.0.5-local"
    }

    // Sideloaded test builds need the same key every time: Android refuses to install an update signed with a different
    // key, and uninstalling first wipes the launcher's settings and trip log. CI runners make a fresh debug key per run,
    // so CI passes a fixed key in SIDELOAD_KEYSTORE (decoded from a repository secret). Without it, local builds keep
    // using the machine's own debug key as before. The key itself is never committed.
    val sideloadKeystore = System.getenv("SIDELOAD_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    if (sideloadKeystore != null) {
        signingConfigs {
            getByName("debug") {
                val password = System.getenv("SIDELOAD_KEYSTORE_PASSWORD") ?: "openlauncher"
                storeFile = sideloadKeystore
                storePassword = password
                keyAlias = System.getenv("SIDELOAD_KEY_ALIAS") ?: "sideload"
                keyPassword = password
            }
        }
    }

    buildTypes {
        debug {
            // Default signing config for normal device testing (restores app visibility)
        }
        release {
            // R8 + resource shrinking: Compose runs noticeably faster in an optimised, non-debuggable build, which
            // matters on a head unit's processor. Signed with the same key as the debug build (the sideload key in
            // CI), so either APK installs over the other.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true // Robolectric (screenshot tests) needs the app's resources
            all { test ->
                // Screenshot tests render the UI with Robolectric: slower, and only wanted when asked for
                // (./gradlew :app:testDebugUnitTest -Pscreenshots). Without the flag they are skipped.
                if (project.hasProperty("screenshots")) {
                    test.filter.includeTestsMatching("*ScreenshotTest")
                    test.systemProperty("roborazzi.test.record", "true")
                    test.maxHeapSize = "2g"
                } else {
                    test.exclude("**/screenshots/**")
                }
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    testImplementation(composeBom)

    // Core
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    // Compose
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")

    // DataStore
    implementation("androidx.datastore:datastore-preferences:1.1.7")

    // Network — weather
    implementation("com.squareup.retrofit2:retrofit:2.12.0")
    implementation("com.squareup.retrofit2:converter-gson:2.12.0")

    // Image loading
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Permissions
    implementation("com.google.accompanist:accompanist-permissions:0.37.3")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // JSON serialization
    implementation("com.google.code.gson:gson:2.13.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // Unit tests (trip tracker, grid, settings)
    testImplementation("junit:junit:4.13.2")

    // Screenshot tests (run with -Pscreenshots): Compose rendered on the JVM by Robolectric, saved by Roborazzi
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.81.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.81.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
