plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "pl.skadspiewa.proba"
    compileSdk = 35
    defaultConfig {
        applicationId = "pl.skadspiewa.proba"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1"
    }
    signingConfigs {
        // Jawny klucz tylko dla tej próbnej aplikacji: dzięki stałemu podpisowi nowa wersja
        // instaluje się na starą. Właściwa aplikacja dostanie własny klucz, poza repozytorium.
        create("proba") {
            storeFile = file("../proba.keystore")
            storePassword = "android"
            keyAlias = "proba"
            keyPassword = "android"
        }
    }
    buildTypes { release { signingConfig = signingConfigs.getByName("proba") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies { testImplementation("junit:junit:4.13.2") }
