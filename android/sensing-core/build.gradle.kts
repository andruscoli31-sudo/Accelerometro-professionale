import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    // I test sui file reali leggono ZIP_CAMMINATA e PT_FILE dall'ambiente; senza, vengono saltati.
    environment("ZIP_CAMMINATA", System.getenv("ZIP_CAMMINATA") ?: "")
    environment("PT_FILE", System.getenv("PT_FILE") ?: "")
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
    }
}
