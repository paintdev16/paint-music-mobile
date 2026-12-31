import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

val skipNativeBuild = providers.gradleProperty("skipNativeBuild")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)
    .get()
val useLockedCargo = providers.environmentVariable("CI")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)
    .get()
val runLocalRustTasks = !skipNativeBuild && !useLockedCargo
val runPlaybackRustTasks = !skipNativeBuild
val jniLibsDir = layout.projectDirectory.dir("src/main/jniLibs")

val playbackCrateDir = rootProject.file("rust-bridge/playback")
val playbackOutput = layout.buildDirectory.dir("native/playback")
val compilePlaybackNative = tasks.register<Exec>("compilePlaybackNative") {
    group = "build"
    description = "Genera libpaint_core_playback.so para Android arm64 con cargo-ndk."
    enabled = runPlaybackRustTasks
    workingDir(playbackCrateDir)
    inputs.dir(File(playbackCrateDir, "src"))
    inputs.file(File(playbackCrateDir, "Cargo.toml"))
    inputs.file(File(playbackCrateDir, "Cargo.lock"))
    outputs.dir(playbackOutput)
    val args = mutableListOf(
        "cargo", "ndk", "-t", "arm64-v8a", "-P", "26",
        "-o", playbackOutput.get().asFile.absolutePath,
        "build", "--release",
    )
    if (useLockedCargo) args.add("--locked")
    commandLine(args)
}

// cargo-ndk también exporta libpaint_core.so como dependencia; copiamos solo libpaint_core_playback.so.
val buildPlaybackNative = tasks.register<Copy>("buildPlaybackNative") {
    group = "build"
    enabled = runPlaybackRustTasks
    dependsOn(compilePlaybackNative)
    from(playbackOutput) { include("arm64-v8a/libpaint_core_playback.so") }
    into(jniLibsDir)
}

val androidBridgeCrateDir = rootProject.file("rust-bridge")
val androidBridgeOutput = layout.buildDirectory.dir("native/android_bridge")
val compileCoreAndroidNative = tasks.register<Exec>("compileCoreAndroidNative") {
    group = "build"
    description = "Genera libpaint_core_android.so para Android arm64 con cargo-ndk."
    enabled = runLocalRustTasks
    workingDir(androidBridgeCrateDir)
    inputs.dir(File(androidBridgeCrateDir, "src"))
    inputs.file(File(androidBridgeCrateDir, "Cargo.toml"))
    inputs.file(File(androidBridgeCrateDir, "Cargo.lock"))
    outputs.dir(androidBridgeOutput)
    val args = mutableListOf(
        "cargo", "ndk", "-t", "arm64-v8a", "-P", "24",
        "-o", androidBridgeOutput.get().asFile.absolutePath,
        "build", "--release",
    )
    if (useLockedCargo) args.add("--locked")
    commandLine(args)
}

val syncCoreAndroidNative = tasks.register<Copy>("syncCoreAndroidNative") {
    group = "build"
    enabled = runLocalRustTasks
    dependsOn(compileCoreAndroidNative)
    from(androidBridgeOutput) { include("arm64-v8a/libpaint_core_android.so") }
    into(jniLibsDir)
}

val localPaintCoreDir = sequenceOf(
    rootProject.file("_paint-core"),
    rootProject.file("../paint-core"),
    File("D:/PROGRAMACION/RUST/paint-core"),
).firstOrNull { File(it, "Cargo.toml").isFile }
val coreNativeOutput = layout.buildDirectory.dir("native/core")
val compileCoreNative = tasks.register<Exec>("compileCoreNative") {
    group = "build"
    description = "Genera libpaint_core.so para Android arm64 desde el checkout local de paint-core si existe."
    enabled = runLocalRustTasks && localPaintCoreDir != null
    if (localPaintCoreDir != null) {
        workingDir(localPaintCoreDir)
        inputs.dir(File(localPaintCoreDir, "src"))
        inputs.file(File(localPaintCoreDir, "Cargo.toml"))
        inputs.file(File(localPaintCoreDir, "Cargo.lock"))
        outputs.dir(coreNativeOutput)
        commandLine(
            "cargo", "ndk", "-t", "arm64-v8a", "-P", "26",
            "-o", coreNativeOutput.get().asFile.absolutePath,
            "build", "--release", "--features", "native-youtube", "--lib",
        )
    }
}

val syncCoreNative = tasks.register<Copy>("syncCoreNative") {
    group = "build"
    enabled = runLocalRustTasks && localPaintCoreDir != null
    dependsOn(compileCoreNative)
    from(coreNativeOutput) { include("arm64-v8a/libpaint_core.so") }
    into(jniLibsDir)
}

tasks.matching { it.name == "mergeDebugJniLibFolders" || it.name == "mergeReleaseJniLibFolders" }.configureEach {
    dependsOn(buildPlaybackNative, syncCoreAndroidNative, syncCoreNative)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)

    androidTestImplementation(libs.androidx.testRunner)
    androidTestImplementation(libs.kotlin.test)
}

val releaseVersionName = providers.gradleProperty("paintMusicVersionName")
    .orElse(providers.environmentVariable("PAINT_MUSIC_VERSION_NAME"))
    .orElse("1.0")
    .get()
val releaseVersionCode = providers.gradleProperty("paintMusicVersionCode")
    .orElse(providers.environmentVariable("PAINT_MUSIC_VERSION_CODE"))
    .map { it.toIntOrNull() ?: 1 }
    .orElse(1)
    .get()

val releaseKeystorePath = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull
val releaseKeystorePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull
val hasReleaseSigning = !releaseKeystorePath.isNullOrBlank() &&
    file(releaseKeystorePath).exists() &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "com.example.paintmusic"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "com.example.paintmusic"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = releaseVersionCode
        versionName = releaseVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }
    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}
