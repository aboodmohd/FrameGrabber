import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Portable toolchain discovery: env vars win, then this repo's local toolchain layout,
// then the conventional ~/.cargo location for Rust.
val userHome = System.getProperty("user.home")
val localToolchain = file("../../.opt/toolchain")
val androidHome = System.getenv("ANDROID_HOME")
    ?: System.getenv("ANDROID_SDK_ROOT")
    ?: if (localToolchain.exists()) "$localToolchain/android-sdk" else ""
val ndkHome = System.getenv("ANDROID_NDK_HOME")
    ?: "$androidHome/ndk/26.3.11579264"
val cargoHome = System.getenv("CARGO_HOME") ?: "$userHome/.cargo"
val cargoPath = System.getenv("CARGO")
    ?: if (file("$cargoHome/bin/cargo").exists()) "$cargoHome/bin/cargo" else "cargo"

android {
    namespace = "com.framegrabber.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.framegrabber.app"
        minSdk = 29
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "2.0.21"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// The Rust engine is built for every ABI and dropped into the app's native library folder.
val rustJniLibs = layout.buildDirectory.dir("rust/jniLibs")

val buildRustLibrary = tasks.register<Exec>("buildRustLibrary") {
    group = "build"
    description = "Cross compiles the Rust frame sampling engine for Android."

    workingDir = file("../rust/framegrabber-core")
    environment("ANDROID_HOME", androidHome)
    environment("ANDROID_NDK_HOME", ndkHome)
    environment("PATH", "$cargoHome/bin:" + System.getenv("PATH"))

    commandLine(
        cargoPath, "ndk",
        "-t", "arm64-v8a",
        "-t", "armeabi-v7a",
        "-t", "x86_64",
        "-o", rustJniLibs.get().asFile.absolutePath,
        "build", "--release",
    )
}

android.sourceSets.getByName("main").jniLibs.srcDir(rustJniLibs)

tasks.named("preBuild") {
    dependsOn(buildRustLibrary)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-android")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-tooling-data")
}