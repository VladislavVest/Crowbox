pluginManagement {
    repositories {
        google()
        // зеркало Maven Central от Google: сам Central иногда отвечает сборкам «429 Too Many Requests»
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // зеркало Maven Central от Google: сам Central иногда отвечает сборкам «429 Too Many Requests»
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        maven("https://jitpack.io")
    }
}
rootProject.name = "Crowbox"
include(":app")
