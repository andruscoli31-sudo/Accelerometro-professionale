import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "it.accelerometro"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.accelerometro.registrazione"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.3.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    // Configurazioni condivise con Python e la pagina web (stessi file, nessuna copia a mano).
    sourceSets["main"].assets.srcDir(rootDir.parentFile.resolve("analisi"))
    androidResources { ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~:!*.sh" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":sensing-core"))
    // Solo AndroidX standard: FileProvider per condividere lo zip della sessione.
    implementation("androidx.core:core-ktx:1.13.1")
    // Interfaccia: modulo :ui (Jetpack Compose). Activity e ViewModel standard AndroidX. Vedi DECISIONI.md.
    implementation(project(":ui"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    testImplementation("junit:junit:4.13.2")
}
