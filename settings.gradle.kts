pluginManagement {
    val kotlinVersion = settings.extra["kotlinVersion"] as String
    val kspVersion = settings.extra["ksp.version"] as String
    val micronautGradlePluginVersion = settings.extra["micronaut.gradle.plugin.version"] as String
    val shadowVersion = settings.extra["shadow.version"] as String

    plugins {
        id("org.jetbrains.kotlin.jvm") version kotlinVersion
        id("org.jetbrains.kotlin.plugin.allopen") version kotlinVersion
        id("com.google.devtools.ksp") version kspVersion
        id("io.micronaut.application") version micronautGradlePluginVersion
        id("com.gradleup.shadow") version shadowVersion
        id("io.micronaut.aot") version micronautGradlePluginVersion
    }
}

rootProject.name = "webhook-service"
