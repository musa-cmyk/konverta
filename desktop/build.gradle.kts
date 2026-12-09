import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Konverta Desktop (Windows): same donut and conversions as the phone app.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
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
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")

    // PDF: text (with the same Arabic-aware line builder as the phone), pages, merge, split, compress.
    implementation("org.apache.pdfbox:pdfbox:2.0.32")
    // Pictures Java cannot read on its own, and camera rotation.
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.11.0")
    implementation("com.twelvemonkeys.imageio:imageio-jpeg:3.11.0")
    implementation("com.drewnoakes:metadata-extractor:2.19.0")

    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // CI points this at the bundled ffmpeg.exe; locally FFmpeg from PATH is used.
    System.getenv("KONVERTA_FFMPEG_DIR")?.let { environment("KONVERTA_FFMPEG_DIR", it) }
    testLogging { events("passed", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

compose.desktop {
    application {
        mainClass = "com.musacmyk.konverta.desktop.MainKt"
        jvmArgs += listOf("-Xmx2g", "-Dfile.encoding=UTF-8")

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Konverta"
            packageVersion = "1.0.0"
            description = "Konversi file di komputer: video, audio, foto, PDF, dokumen"
            vendor = "musa-cmyk"
            copyright = "MIT. FFmpeg: GPL. Apache PDFBox: Apache 2.0."
            // resources/windows/ffmpeg.exe is put there by CI before packaging.
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            includeAllModules = true

            windows {
                iconFile.set(project.file("icons/konverta.ico"))
                menuGroup = "Konverta"
                shortcut = true
                menu = true
                perUserInstall = true
                dirChooser = true
                upgradeUuid = "6f1f3c2e-6a8b-4d2e-9a55-7d4b0f6a2c11"
            }
            linux {
                iconFile.set(project.file("icons/konverta.png"))
            }
        }
    }
}
