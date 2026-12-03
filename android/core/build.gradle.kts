// Cœur partagé : modèle, format des fichiers, lecture et écriture du dossier MarkGo.
// Pur Kotlin/JVM, sans dépendance Android, testé sur ../../samples.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(kotlin("test"))
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test {
    useJUnitPlatform()
    systemProperty("markgo.samples", rootProject.file("../samples").absolutePath)
}
