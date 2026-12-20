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
    implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")

    // PDF: text (with the same Arabic-aware line builder as the phone), pages, merge, split, compress.
    implementation("org.apache.pdfbox:pdfbox:2.0.32")
    // Pictures Java cannot read on its own, and camera rotation.
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.11.0")
    implementation("com.twelvemonkeys.imageio:imageio-jpeg:3.11.0")
    implementation("com.drewnoakes:metadata-extractor:2.19.0")
    // OCR for scanned PDFs and photos (Tesseract; the Windows library ships inside the jar).
    implementation("net.sourceforge.tess4j:tess4j:5.13.0") {
        exclude(group = "org.apache.pdfbox") // we use PDFBox 2 ourselves; Tess4J's PDF helpers are not used
        exclude(group = "org.ghost4j")
        exclude(group = "org.jboss")
        exclude(group = "com.github.jai-imageio") // not needed for doOCR(BufferedImage); its licence carries an extra disclaimer
    }

    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Dfile.encoding=UTF-8", "-Djna.encoding=UTF-8", "-Dstdout.encoding=UTF-8")
    // CI points this at the bundled ffmpeg.exe; locally FFmpeg from PATH is used.
    System.getenv("KONVERTA_FFMPEG_DIR")?.let { environment("KONVERTA_FFMPEG_DIR", it) }
    environment("KONVERTA_TESSDATA_DIR", project.file("resources/common").absolutePath)
    testLogging { events("passed", "failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

compose.desktop {
    application {
        mainClass = "com.musacmyk.konverta.desktop.MainKt"
        val appVersion = providers.gradleProperty("appVersion").getOrElse("1.1.0")
        jvmArgs += listOf("-Xmx2g", "-Dfile.encoding=UTF-8", "-Djna.encoding=UTF-8", "-Dkonverta.version=$appVersion")

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Konverta"
            licenseFile.set(rootProject.file("LICENSE"))
            vendor = "musa-cmyk · Ruang Digital"
            copyright = "© 2026 musa-cmyk · Ruang Digital. GPL-3.0-or-later."
            packageVersion = providers.gradleProperty("appVersion").getOrElse("1.1.0")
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
