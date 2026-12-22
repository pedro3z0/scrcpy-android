import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

// Keep the client protocol version in sync with the scrcpy submodule.
val scrcpyVersion: String = file("../scrcpy/meson.build")
    .takeIf { it.exists() }
    ?.readText()
    ?.let { text -> Regex("""version\s*:\s*'([^']+)'""").find(text)?.groupValues?.get(1) }
    ?: "5.1"

android {
    namespace = "app.p3dr0.scrcpyclient"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "app.p3dr0.scrcpyclient"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        // The scrcpy server rejects clients with a different version.
        buildConfigField("String", "SCRCPY_SERVER_VERSION", "\"$scrcpyVersion\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    lint {
        // Translations are partially maintained (pt-BR); do not fail on the gap.
        disable += "MissingTranslation"
    }
    
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    
    kotlin {
        jvmToolchain(17)
    }
    
    buildFeatures {
        compose = true
        buildConfig = true
    }
    
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // Duplicated by the BouncyCastle 1.87 modules.
            excludes += "META-INF/LICENSE.md"
            excludes += "META-INF/NOTICE.md"
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
        jniLibs {
            useLegacyPackaging = false
        }
    }

    configurations.all {
        exclude(group = "org.bouncycastle", module = "bcprov-jdk15to18")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // Core Android
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.documentfile)

    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)

    // Hilt
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.android.compiler)

    // Coroutines
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // DataStore for settings persistence
    implementation(libs.datastore.preferences)

    // Shizuku
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    // ADB and crypto
    implementation(libs.libadb.android)
    implementation(libs.conscrypt.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.bouncycastle.bcprov)
    implementation(libs.bouncycastle.bcpkix)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
}

// Scrcpy Server Auto-Sync
val scrcpyRoot = file("../scrcpy")
val scrcpyServerDir = file("../scrcpy/server")
val serverApkOutput = file("../scrcpy/server/build/outputs/apk/debug/server-debug.apk")
val assetsServerPath = file("src/main/assets/scrcpy-server.jar")

tasks.register<Exec>("buildScrcpyServer") {
    group = "scrcpy"
    description = "Builds the scrcpy server natively from the adjacent folder"
    workingDir = scrcpyRoot
    // The scrcpy submodule has no local.properties, so pass the SDK used by
    // this build explicitly (read from local.properties or the environment).
    val sdkDir = rootProject.file("local.properties")
        .takeIf { it.exists() }
        ?.let { props ->
            Properties().apply { props.inputStream().use { load(it) } }.getProperty("sdk.dir")
        }
        ?: System.getenv("ANDROID_HOME")
    if (sdkDir != null) {
        environment("ANDROID_HOME", sdkDir)
        environment("ANDROID_SDK_ROOT", sdkDir)
    }
    commandLine = if (org.gradle.internal.os.OperatingSystem.current().isWindows) {
        listOf("cmd", "/c", "gradlew.bat", ":server:assembleDebug")
    } else {
        listOf("./gradlew", ":server:assembleDebug")
    }
}

tasks.register<Copy>("syncScrcpyServer") {
    group = "scrcpy"
    description = "Copies the compiled scrcpy server to assets"
    dependsOn("buildScrcpyServer")

    from(serverApkOutput)
    into("src/main/assets")
    rename { "scrcpy-server.jar" }
}

// Hook into preBuild ONLY if the adjacent scrcpy project exists AND we explicitly request it or the asset is missing
val forceBuild = project.hasProperty("buildServer") && project.property("buildServer").toString().toBoolean()
val envBuild = System.getenv("BUILD_SCRCPY_SERVER")?.toBoolean() ?: false
val assetMissing = !file("src/main/assets/scrcpy-server.jar").exists()

if (scrcpyServerDir.exists() && (forceBuild || envBuild || assetMissing)) {
    tasks.named("preBuild") {
        dependsOn("syncScrcpyServer")
    }
}

