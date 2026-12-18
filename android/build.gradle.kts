import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val dionisioVersion = rootProject.extra["dionisioVersion"] as String
// 1.2.3 -> 10203
val dionisioVersionCode = dionisioVersion.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    .let { (it.getOrElse(0) { 0 } * 10000) + (it.getOrElse(1) { 0 } * 100) + it.getOrElse(2) { 0 } }

// Assinatura: keystore.properties na raiz (fora do Git).
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply { if (keystorePropsFile.isFile) keystorePropsFile.inputStream().use { load(it) } }

// O APK publicado é só para celulares ARM de 64 bits; -Pdionisio.abis=x86_64 gera um para o emulador.
val abis = providers.gradleProperty("dionisio.abis").orElse("arm64-v8a").get().split(',')

android {
    namespace = "app.dionisio.android"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.ald3b4r4n.dionisio"
        minSdk = 29
        targetSdk = 37
        versionCode = dionisioVersionCode
        versionName = dionisioVersion
        ndk { abiFilters += abis }
    }

    androidResources {
        localeFilters += listOf("pt-rBR")
        // O modelo de IA é lido direto do APK, sem descompactar.
        noCompress += "onnx"
    }

    sourceSets {
        getByName("main") {
            // Motor, formatos e interface compartilhados com o Windows (mesmo código-fonte).
            kotlin.directories.add("../shared/src/main/kotlin")
            resources.directories.add("../shared/src/main/resources")
        }
        // -Pdionisio.autoteste põe o autoteste numa build final, para conferir a compactação do código.
        if (providers.gradleProperty("dionisio.autoteste").isPresent) getByName("release") { kotlin.directories.add("src/debug/kotlin") }
    }

    signingConfigs {
        if (keystorePropsFile.isFile) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF") }
    }

    lint { checkReleaseBuilds = false }

    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

base { archivesName.set("Dionisio-$dionisioVersion") }

// Versão do app, igual à do Windows.
abstract class GenerateVersion : DefaultTask() {
    @get:Input abstract val version: Property<String>
    @get:OutputDirectory abstract val out: DirectoryProperty
    @TaskAction fun run() {
        val f = out.get().file("app/dionisio/BuildInfo.kt").asFile
        f.parentFile.mkdirs()
        f.writeText("package app.dionisio\n\nobject BuildInfo {\n    const val VERSION = \"${version.get()}\"\n}\n")
    }
}

// Modelo de recorte (IS-Net), o mesmo do Windows, baixado por scripts/get-codecs.ps1.
abstract class ModelAssets : DefaultTask() {
    @get:InputFile abstract val model: RegularFileProperty
    @get:OutputDirectory abstract val out: DirectoryProperty
    @TaskAction fun run() { model.get().asFile.copyTo(out.get().file("recorte.onnx").asFile, overwrite = true) }
}

// O binário do Skia vem na raiz de um .jar; o Android só empacota bibliotecas nativas de jniLibs.
val skikoNative: Configuration by configurations.creating { isTransitive = false }
abstract class SkikoJni : DefaultTask() {
    @get:InputFiles abstract val jars: ConfigurableFileCollection
    @get:OutputDirectory abstract val out: DirectoryProperty
    @get:Inject abstract val fs: FileSystemOperations
    @get:Inject abstract val archives: ArchiveOperations
    @TaskAction fun run() {
        fs.delete { delete(out) }
        for (jar in jars) {
            val abi = if ("arm64" in jar.name) "arm64-v8a" else "x86_64"
            fs.copy { from(archives.zipTree(jar)) { include("*.so") }; into(out.dir(abi)) }
        }
    }
}
val skikoJni = tasks.register<SkikoJni>("skikoJni") {
    jars.from(skikoNative.filter { f -> abis.any { (if (it == "arm64-v8a") "arm64" else "x64") in f.name } })
}

val generateVersion = tasks.register<GenerateVersion>("generateVersion") { version.set(dionisioVersion) }
val modelAssets = tasks.register<ModelAssets>("modelAssets") {
    model.set(rootProject.layout.projectDirectory.file("codecs/windows/ia/recorte.onnx"))
}

androidComponents {
    onVariants { v ->
        v.sources.kotlin?.addGeneratedSourceDirectory(generateVersion, GenerateVersion::out)
        v.sources.assets?.addGeneratedSourceDirectory(modelAssets, ModelAssets::out)
        v.sources.jniLibs?.addGeneratedSourceDirectory(skikoJni, SkikoJni::out)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.skiko.android)
    skikoNative(libs.skiko.android.arm64)
    skikoNative(libs.skiko.android.x64)
    implementation(libs.onnxruntime.android)
    implementation(libs.avif.coder)
    implementation(libs.jxl.coder)
    implementation(libs.mlkit.text)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.junit)
}
