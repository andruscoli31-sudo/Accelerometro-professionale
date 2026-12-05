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

// sensing-core: logica pura Kotlin (campione, sorgente astratta, scrittura, monitor, analisi,
//               preset, motore audio, fasi del passo), senza Android.
// ui: schermate Jetpack Compose (solo interfaccia: ricevono uno stato e restituiscono azioni).
// app: attività, sensori (PhoneSource), audio (AudioTrack), salvataggio, collegamento tra le parti.
include(":sensing-core", ":ui", ":app")
