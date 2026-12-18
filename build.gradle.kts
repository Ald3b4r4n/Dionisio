// AGP 9 traz Kotlin integrado para o módulo Android; o KGP do classpath atende o desktop
// e mantém os dois módulos no mesmo compilador.
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

// Versão única do projeto (Windows e Android). Sobrescreva com -Pdionisio.version=1.2.3
val dionisioVersion: String = providers.gradleProperty("dionisio.version").orElse("1.0.0").get()
allprojects {
    extra["dionisioVersion"] = dionisioVersion
}
