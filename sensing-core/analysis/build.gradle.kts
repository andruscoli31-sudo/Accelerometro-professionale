// Libreria di analisi del cammino: Kotlin puro, nessuna dipendenza Android né di terze parti.
// Le sole dipendenze sono quelle di test (kotlin-test + JUnit 5).
plugins {
    kotlin("jvm") version "2.1.21"
}

group = "it.accelerometro.sensingcore"
version = "0.1.0"

// Bytecode Java 17, compatibile con Android.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // File reali opzionali: i test che li usano si saltano se le variabili non sono impostate.
    environment("ZIP_CAMMINATA", System.getenv("ZIP_CAMMINATA") ?: "")
    environment("PT_FILE", System.getenv("PT_FILE") ?: "")
    // Cartella in cui i test scrivono ingressi e risultati per il test di parità con JavaScript.
    systemProperty("parita.dir", layout.buildDirectory.dir("parita").get().asFile.absolutePath)
    systemProperty("config.path", rootDir.resolve("../../analisi/config.json").absolutePath)
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
