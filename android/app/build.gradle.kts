plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "pl.skadspiewa"
    compileSdk = 35
    defaultConfig {
        applicationId = "pl.skadspiewa.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1"
        // Telefony mają arm64-v8a; emulator w testach dostaje -Pabi=x86_64.
        ndk { abiFilters += (project.findProperty("abi") as String? ?: "arm64-v8a") }
    }
    signingConfigs {
        // Stały podpis pozwala instalować nową wersję na starą. Klucz jest jawny, więc nie dowodzi,
        // kto zbudował plik: przed wydaniem w sklepie trzeba go zastąpić kluczem spoza repozytorium.
        create("proba") {
            storeFile = file("../proba.keystore")
            storePassword = "android"
            keyAlias = "proba"
            keyPassword = "android"
        }
    }
    buildTypes { release { signingConfig = signingConfigs.getByName("proba") } }
    // Modele są czytane prosto z pliku aplikacji, bez kopiowania do pamięci, więc nie mogą być spakowane.
    androidResources { noCompress += "onnx" }
    packaging { jniLibs.useLegacyPackaging = true }
    lint { checkReleaseBuilds = false }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    testImplementation("junit:junit:4.13.2")
}
