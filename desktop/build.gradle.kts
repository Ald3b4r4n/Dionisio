import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

val dionisioVersion = rootProject.extra["dionisioVersion"] as String

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// O pacote da ONNX Runtime traz binários de todos os sistemas (190 MB). Aqui ficam só as classes:
// a DLL do Windows vem com o modelo, em codecs/windows/ia.
val onnx: Configuration by configurations.creating
val onnxClasses = tasks.register<Jar>("onnxClasses") {
    archiveFileName.set("onnxruntime-classes.jar")
    destinationDirectory.set(layout.buildDirectory.dir("onnx"))
    from(onnx.elements.map { files -> files.map { zipTree(it) } }) {
        include("ai/onnxruntime/**/*.class")
        includeEmptyDirs = false
    }
}

dependencies {
    onnx(libs.onnxruntime)
    implementation(files(onnxClasses))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.pdfbox)
    implementation(libs.jna)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.junit)
}

// Versão do app gerada a partir do Gradle.
val generateVersion = tasks.register("generateVersion") {
    val out = layout.buildDirectory.dir("generated/version")
    val v = dionisioVersion
    inputs.property("version", v)
    outputs.dir(out)
    doLast {
        val f = out.get().file("app/dionisio/BuildInfo.kt").asFile
        f.parentFile.mkdirs()
        f.writeText("package app.dionisio\n\nobject BuildInfo {\n    const val VERSION = \"$v\"\n}\n")
    }
}
sourceSets["main"].kotlin.srcDir(generateVersion)
// Motor, formatos e interface compartilhados com o Android (mesmo código-fonte).
sourceSets["main"].kotlin.srcDir("../shared/src/main/kotlin")
sourceSets["main"].resources.srcDir("../shared/src/main/resources")

// Codecs nativos (ImageMagick e libjxl), obtidos por scripts/get-codecs.ps1.
val codecsDir = rootProject.layout.projectDirectory.dir("codecs")

tasks.withType<JavaExec>().configureEach { systemProperty("dionisio.codecs", codecsDir.dir("windows").asFile.absolutePath) }
tasks.withType<Test>().configureEach {
    systemProperty("dionisio.codecs", codecsDir.dir("windows").asFile.absolutePath)
    systemProperty("java.awt.headless", "false")
    maxHeapSize = "2g"
    testLogging { events("failed", "skipped"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

compose.desktop {
    application {
        mainClass = "app.dionisio.MainKt"
        jvmArgs += listOf(
            "-Xms96m", "-Xmx3g", "-XX:+UseG1GC", "-XX:+ExplicitGCInvokesConcurrent", "-XX:G1PeriodicGCInterval=20000",
            "-Dfile.encoding=UTF-8", "-Dsun.stdout.encoding=UTF-8",
        )

        nativeDistributions {
            // codecs/windows vira app/resources no pacote.
            appResourcesRootDir.set(codecsDir)
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "Dionisio"
            packageVersion = dionisioVersion
            // Só ASCII: o jpackage grava a descrição no .exe sem UTF-8.
            description = "Dionisio image editor"
            vendor = "Antonio Rafael"
            copyright = "Copyright 2026 Antonio Rafael. MIT License."
            licenseFile.set(rootProject.file("LICENSE"))
            modules("java.naming", "jdk.unsupported", "java.net.http", "java.prefs", "java.management", "jdk.crypto.ec", "java.desktop", "java.datatransfer")

            windows {
                iconFile.set(rootProject.file("art/dionisio.ico"))
                menuGroup = "Dionisio"
                menu = true
                shortcut = true
                dirChooser = true
                perUserInstall = true
                // Fixo para que novas versões atualizem a instalação existente.
                upgradeUuid = "5c0e7a1d-94b3-4f0c-8a62-d1f3b7c2e946"
                fileAssociation("application/x-dionisio", "dionisio", "Projeto do Dionisio", rootProject.file("art/dionisio.ico"))
            }
        }
    }
}

// Capturas das telas reais para revisão visual e README (não entram no pacote).
tasks.register<JavaExec>("screenshots") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    workingDir = rootProject.projectDir
    mainClass.set("app.dionisio.ScreenshotsKt")
    args(providers.gradleProperty("shotsDir").orElse(layout.buildDirectory.dir("screenshots").get().asFile.absolutePath).get())
}
