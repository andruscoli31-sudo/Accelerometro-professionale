pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Accelerometro"
include(":app")

// Libreria di analisi condivisa (Kotlin puro): stessa sorgente usata dai test e dal porting JavaScript.
includeBuild("../sensing-core/analysis")
