plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

import java.util.Properties

// The release signing key is never in the repository: CI gets it from GitHub secrets (as environment variables),
// a developer's machine from an untracked keystore.properties next to this project
val keystoreProperties = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) load(f.inputStream())
}
fun signing(env: String, prop: String): String? = System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProperties.getProperty(prop)
val releaseStoreFile: File? = signing("NIBL_KEYSTORE_FILE", "STORE_FILE")?.let { project.file(it) }
    ?: rootProject.file("keystore/release.jks").takeIf { it.exists() }
val hasReleaseKey = releaseStoreFile?.exists() == true && signing("NIBL_STORE_PASSWORD", "STORE_PASSWORD") != null

android {
    namespace = "com.bytelog.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bytelog.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 94
        versionName = "1.56.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "APP_NAME", "\"Salt\"")
        // USDA FoodData Central key for food search: -PusdaApiKey=… or USDA_API_KEY in the environment (CI
        // secret). Never committed; without one, search uses USDA's rate-limited DEMO_KEY.
        val usdaKey = providers.gradleProperty("usdaApiKey").orElse(providers.environmentVariable("USDA_API_KEY")).getOrElse("")
        buildConfigField("String", "USDA_API_KEY", "\"${usdaKey.replace("\"", "")}\"")

        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
        }
    }

    signingConfigs {
        if (hasReleaseKey) create("release") {
            storeFile = releaseStoreFile
            storePassword = signing("NIBL_STORE_PASSWORD", "STORE_PASSWORD")
            keyAlias = signing("NIBL_KEY_ALIAS", "KEY_ALIAS")
            keyPassword = signing("NIBL_KEY_PASSWORD", "KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            // R8 removes the library code the app never uses (most of the APK); the app's own classes are kept whole
            isMinifyEnabled = true
            isShrinkResources = true
            // Without the key (a fork, a fresh clone) the release build is unsigned rather than failing
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            // Signed like releases when the key is here, so a debug build updates in place; else Android's debug key
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
    }

    // Both flavors are **Salt**, with no server: Room on the phone holds everything.
    // `play`: Google Play (com.cor925.salt), with the optional Cor925 account (Firebase project cor-1-9-25) that
    //         mirrors Room to Firestore. Play updates the app, so there is no self-updater.
    // `foss`: the open-source build on GitHub releases (com.bytelog.app, the id Nibl had, so existing installs update
    //         in place and keep their data). No account and no Google services; self-updating from GitHub releases.
    // The wear module has the same flavors and ids: the Data Layer only pairs apps with the same applicationId.
    flavorDimensions += "distribution"
    productFlavors {
        create("play") {
            dimension = "distribution"
            applicationId = "com.cor925.salt"
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("boolean", "COR925_ACCOUNT", "true")
            // Full Health Connect support (nutrition, hydration, weight, body fat, activity, sleep, vitals, history & background sync)
            buildConfigField("boolean", "HEALTH_EXTENDED", "true")
        }
        create("foss") {
            dimension = "distribution"
            buildConfigField("boolean", "SELF_UPDATE", "true")
            buildConfigField("boolean", "COR925_ACCOUNT", "false")
            // Every Health Connect type the app reads, and its history (for the import of past meals)
            buildConfigField("boolean", "HEALTH_EXTENDED", "true")
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlinOptions {
        jvmTarget = "21"
    }

    packaging {
        jniLibs {
            // Compressed in the APK (unpacked at install): the model runtime alone is 26 MB uncompressed
            useLegacyPackaging = true
            // The on-phone model runtime only for 64-bit ARM phones: a 1B model doesn't fit older phones anyway,
            // and leaving out the other copies keeps the APK about 80 MB smaller
            excludes += listOf(
                "lib/armeabi-v7a/libllm_inference_engine_jni.so",
                "lib/x86/libllm_inference_engine_jni.so",
                "lib/x86_64/libllm_inference_engine_jni.so",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // Robolectric tests (Room migration, Compose screens) need resources and the merged manifest.
            isIncludeAndroidResources = true
            all { test ->
                // ./gradlew testDebugUnitTest -Pbytelog.screenshots=/some/dir saves screen renders as PNGs.
                project.findProperty("bytelog.screenshots")?.let { test.systemProperty("bytelog.screenshots", it) }
                // Optional live MCP server for McpClientTest (-Pbytelog.mcp.url=… -Pbytelog.mcp.token=…).
                project.findProperty("bytelog.mcp.url")?.let { test.systemProperty("bytelog.mcp.url", it) }
                project.findProperty("bytelog.mcp.token")?.let { test.systemProperty("bytelog.mcp.token", it) }
                test.systemProperty(
                    "robolectric.dependency.repo.url",
                    System.getProperty("robolectric.dependency.repo.url") ?: "https://maven-central.storage-download.googleapis.com/maven2"
                )
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    // Installs the baseline profile (src/main/baseline-prof.txt, plus the ones Compose ships) so the startup
    // code is compiled ahead of time from the first launch, not after several slow ones
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    // Compose BOM
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.haze)
    implementation(libs.androidx.health.connect)
    debugImplementation(libs.androidx.ui.tooling)

    // Coroutines & Serialization
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)

    // Wear OS companion bridge
    implementation(project(":wear-shared"))
    implementation(libs.play.services.wearable)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // OkHttp
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)

    // CameraX & ML Kit
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.mlkit.text)
    // On-phone model for the assistant (Gemma, or another .task model the user downloads)
    implementation(libs.mediapipe.genai)
    implementation(libs.guava)

    // DataStore & WorkManager
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.work)

    // Cor925 account: Firebase Auth + Firestore + Sign in with Google, Google Play build only
    "playImplementation"(platform(libs.firebase.bom))
    "playImplementation"(libs.firebase.auth)
    "playImplementation"(libs.firebase.firestore)
    "playImplementation"(libs.androidx.credentials)
    "playImplementation"(libs.androidx.credentials.play)
    "playImplementation"(libs.googleid)
    // Gemini Nano, built into some phones (needs Google Play services)
    "playImplementation"(libs.mlkit.genai.prompt)

    // Recipe import (Schema.org JSON-LD / microdata)
    implementation(libs.jsoup)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.test.manifest)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
