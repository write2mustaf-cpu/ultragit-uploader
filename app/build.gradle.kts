import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

val keystoreProperties = Properties().apply {
    val f = rootProject.file("signing/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "dev.ultragit.uploader"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.ultragit.uploader"
        minSdk = 24
        targetSdk = 35
        versionCode = 51
        versionName = "3.1.2"
        resourceConfigurations += listOf("en", "ar", "ru")
        vectorDrawables.useSupportLibrary = true

        val oauthClient = providers.gradleProperty("ultragit.oauthClientId").orNull
            ?: System.getenv("ULTRAGIT_OAUTH_CLIENT_ID") ?: ""
        buildConfigField("String", "OAUTH_CLIENT_ID", "\"$oauthClient\"")
    }

    // Repositories that build the source themselves (F-Droid, IzzyOnDroid) have no keystore and
    // expect an unsigned APK, so the release config only exists when the key is actually present.
    val releaseKeystore = rootProject.file(
        keystoreProperties.getProperty("storeFile") ?: "signing/ultragit-release.jks"
    )

    signingConfigs {
        if (releaseKeystore.exists()) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = keystoreProperties.getProperty("storePassword") ?: System.getenv("ULTRAGIT_STORE_PASSWORD")
                keyAlias = keystoreProperties.getProperty("keyAlias") ?: "ultragit"
                keyPassword = keystoreProperties.getProperty("keyPassword") ?: System.getenv("ULTRAGIT_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-Xjvm-default=all")
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        )
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        // Overridable so the large-file test can prove streaming under a small heap:
        // gradle :app:testDebugUnitTest -PtestMaxHeap=256m --tests '*LargeFileStreamingTest*'
        unitTests.all {
            it.maxHeapSize = (project.findProperty("testMaxHeap") as String?) ?: "2g"
            // Opt-in switches come from -P flags and are always set explicitly, empty included: a
            // test JVM that inherits a stale daemon environment once ran the live suite by accident.
            fun prop(name: String) = (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() }
            listOf("ULTRAGIT_LIVE_TESTS", "ULTRAGIT_TEST_REPO", "ULTRAGIT_SCREENSHOTS",
                "ULTRAGIT_LIVE_BYTES", "ULTRAGIT_LIVE_PART", "ULTRAGIT_LARGE_TESTS",
                "ULTRAGIT_LARGE_BYTES").forEach { key ->
                val value = when (key) {
                    "ULTRAGIT_LIVE_TESTS" -> prop("live")
                    "ULTRAGIT_TEST_REPO" -> prop("repo")
                    "ULTRAGIT_SCREENSHOTS" -> prop("screenshots")
                    else -> prop(key)
                }
                it.environment(key, value ?: "")
            }
            // The token stays in the environment: a secret must not sit in a command line.
            System.getenv("GITHUB_TOKEN")?.let { token -> it.environment("GITHUB_TOKEN", token) }
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.2")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.documentfile:documentfile:1.0.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.work:work-testing:2.10.5")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
