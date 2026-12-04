pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Accelerometro"

// sensing-core: logica pura Kotlin (campione, sorgente astratta, scrittura, monitor), senza Android.
// app: interfaccia Android e PhoneSource.
include(":sensing-core", ":app")
