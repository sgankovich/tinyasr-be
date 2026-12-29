plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "by.tinyasr.dictation"
    compileSdk = 35
    ndkVersion = "26.1.10909125"

    defaultConfig {
        applicationId = "by.tinyasr.dictation"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        resourceConfigurations += listOf("be", "en")

        ndk {
            abiFilters += "arm64-v8a"
        }

        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                arguments += listOf(
                    "-DANDROID_STL=c++_static",
                    "-DTINYASR_BRIDGE_DIR=${rootDir}/native/bridge",
                    "-DTINYASR_TARGET_DIR=${rootDir}/build/tinyasr"
                )
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        viewBinding = true
    }

    androidResources {
        noCompress += listOf("tzf", "onnx")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
}

val generatedBeStringsDir = layout.buildDirectory.dir("generated/res/beStrings")

val syncBelarusianStrings by tasks.registering(Sync::class) {
    group = "build"
    description = "Generates explicit values-be/strings.xml from canonical values/strings.xml."
    from(layout.projectDirectory.file("src/main/res/values/strings.xml"))
    into(generatedBeStringsDir.map { it.dir("values-be") })
}

android.sourceSets.named("main") {
    res.srcDir(generatedBeStringsDir)
}

val checkTinyAsrModels by tasks.registering {
    group = "build"
    description = "Checks that the offline TinyASR models are downloaded."
    val modelDirectory = rootDir.resolve("app/src/main/assets/models")
    doLast {
        val missing = listOf("be.tzf", "en-ru-uk.tzf", "silero_vad.onnx")
            .filterNot { modelDirectory.resolve(it).isFile }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Missing TinyASR models: ${missing.joinToString()}. " +
                    "Run ./scripts/download-models.sh first."
            )
        }
    }
}

val buildTinyAsrAndroid by tasks.registering(Exec::class) {
    group = "build"
    description = "Builds the Rust TinyASR bridge for Android ARM64."
    workingDir = rootDir
    commandLine("bash", "scripts/build-tinyasr-android.sh")
    environment("ANDROID_NDK_HOME", android.ndkDirectory.absolutePath)
    environment("CARGO_TARGET_DIR", rootDir.resolve("build/tinyasr").absolutePath)
    dependsOn(checkTinyAsrModels)
}

tasks.named("preBuild") {
    dependsOn(buildTinyAsrAndroid, syncBelarusianStrings)
}
