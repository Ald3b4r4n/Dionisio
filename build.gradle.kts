plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

// Versão única do projeto. Sobrescreva com -Pdionisio.version=1.2.3
val dionisioVersion: String = providers.gradleProperty("dionisio.version").orElse("1.0.0").get()
allprojects {
    extra["dionisioVersion"] = dionisioVersion
}
