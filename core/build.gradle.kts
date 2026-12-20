// Code shared by the Android app and Konverta Desktop: no Android, no UI.
plugins {
    `java-library`
    id("org.jetbrains.kotlin.jvm")
}

dependencies {
    // Bell, donation and attribution (shared standard features); KonvertaIdentity lives in this module.
    api(project(":standar"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
