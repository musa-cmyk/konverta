// Standard features shared by all musa-cmyk apps (bell, donation, attribution). Pure Kotlin: copy this folder to
// reuse it, then give the app one AppIdentity and the small platform UI (see README in this folder).
plugins {
    id("org.jetbrains.kotlin.jvm")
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

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    systemProperty("infoJson", rootProject.file("meta/info.json").absolutePath)
}
