plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

import java.util.Properties

// Uses the exact same signing key as :app so Wearable Data Layer pairs phone and watch seamlessly.
val keystoreProperties = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) load(f.inputStream())
}
fun signing(env: String, prop: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProperties.getProperty(prop)
val releaseStoreFile: File? = signing("NIBL_KEYSTORE_FILE", "STORE_FILE")?.let { project.file(it) }
    ?: rootProject.file("keystore/release.jks").takeIf { it.exists() }
val hasReleaseKey = releaseStoreFile?.exists() == true && signing("NIBL_STORE_PASSWORD", "STORE_PASSWORD") != null

android {
    namespace = "com.bytelog.wear"
    compileSdk = 36

    defaultConfig {
        // Must match :app's applicationId for Wearable Data Layer communication.
        applicationId = "com.bytelog.app"
        minSdk = 30
        targetSdk = 36
        versionCode = 88
        versionName = "1.55.0"
    }

    // Same flavors and application ids as :app (the Data Layer only pairs a watch app with a phone app of the same
    // applicationId and signing key): `play` = com.cor925.salt (Salt), `foss` = com.bytelog.app.
    flavorDimensions += "distribution"
    productFlavors {
        create("play") { dimension = "distribution"; applicationId = "com.cor925.salt" }
        create("foss") { dimension = "distribution" }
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
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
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

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            // Robolectric renders of the Compose screens need resources and the merged manifest.
            isIncludeAndroidResources = true
            all { test ->
                // ./gradlew :wear:testDebugUnitTest -Pbytelog.screenshots=/some/dir saves round-watch renders as PNGs.
                project.findProperty("bytelog.screenshots")?.let { test.systemProperty("bytelog.screenshots", it) }
                test.systemProperty(
                    "robolectric.dependency.repo.url",
                    System.getProperty("robolectric.dependency.repo.url") ?: "https://maven-central.storage-download.googleapis.com/maven2"
                )
            }
        }
    }
}

dependencies {
    implementation(project(":wear-shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Compose & Wear Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.navigation)
    debugImplementation(libs.androidx.ui.tooling)

    // Wear OS Data Layer
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.guava)

    // Wear OS Tile (ProtoLayout Material 3) & Watch Face Complication
    implementation(libs.wear.tiles)
    implementation(libs.wear.tiles.material)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.material)
    implementation(libs.wear.protolayout.material3)
    implementation(libs.wear.protolayout.expression)
    implementation(libs.wear.complications.data.source.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.ui.test.junit4)
    // The real Tiles renderer, so unit tests can inflate the tile (debug-only: its resources must be merged)
    debugImplementation(libs.wear.tiles.renderer)
    debugImplementation(libs.androidx.ui.test.manifest)
}
