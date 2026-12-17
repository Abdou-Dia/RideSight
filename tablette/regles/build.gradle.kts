// Règles de RideSight sans Android : sélection des événements, alertes d'approche, thème jour/nuit.
// Testées sur un ordinateur ; doivent donner les mêmes résultats que scripts/selection.py.
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    testImplementation(kotlin("test"))
}
tasks.test {
    useJUnitPlatform()
    systemProperty("ridesight.racine", rootProject.projectDir.parentFile.absolutePath)
}
