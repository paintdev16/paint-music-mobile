import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

val playbackOutput = layout.buildDirectory.dir("native/playback")
val compilePlaybackNative = tasks.register<Exec>("compilePlaybackNative") {
    group = "build"
    description = "Genera libpaint_core_playback para Android arm64 con cargo-ndk."
    workingDir(rootProject.file("rust-bridge/playback"))
    commandLine(
        "cargo", "ndk", "-t", "arm64-v8a", "-P", "26",
        "-o", playbackOutput.get().asFile.absolutePath,
        "build", "--release", "--locked",
    )
}

// cargo-ndk also exports the dependency libpaint_core.so. Keep the standalone SDK build.
val buildPlaybackNative = tasks.register<Copy>("buildPlaybackNative") {
    group = "build"
    dependsOn(compilePlaybackNative)
    from(playbackOutput) { include("arm64-v8a/libpaint_core_playback.so") }
    into(layout.projectDirectory.dir("src/main/jniLibs"))
}

tasks.matching { it.name.endsWith("JniLibFolders") }.configureEach {
    mustRunAfter(buildPlaybackNative)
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
