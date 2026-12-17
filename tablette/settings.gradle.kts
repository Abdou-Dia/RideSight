pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        kotlin("jvm") version "2.0.21"
        kotlin("android") version "2.0.21"
        kotlin("plugin.serialization") version "2.0.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
        id("com.android.application") version "8.7.3"
        id("app.cash.paparazzi") version "1.3.5"
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "RideSight"
include(":regles")
// L'application Android ne se configure que si le SDK Android est présent (local.properties ou ANDROID_HOME).
val sdk = file("local.properties").takeIf { it.exists() }?.readText()?.contains("sdk.dir") == true ||
    System.getenv("ANDROID_HOME") != null
if (sdk) include(":app")
