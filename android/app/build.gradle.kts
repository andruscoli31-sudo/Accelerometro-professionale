plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "it.accelerometro.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.accelerometro.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    // analisi/config.json entra negli asset dell'app: unica fonte dei parametri.
    sourceSets["main"].assets.srcDirs("../../analisi")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Nessuna libreria di terze parti: solo la libreria di analisi del progetto.
    implementation("it.accelerometro.sensingcore:analysis:0.1.0")
}
