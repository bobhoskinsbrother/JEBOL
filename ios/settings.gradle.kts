pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "jebol-ios"

val optionalParts = settingsDir.resolve("../optional").listFiles { part -> part.resolve("build.gradle.kts").isFile }!!
    .map { it.name }.sorted()
(gradle as ExtensionAware).extra["optionalParts"] = optionalParts

includeBuild("..") {
    dependencySubstitution {
        substitute(module("dev.jebol:jebol")).using(project(":"))
        substitute(module("dev.jebol:debugger")).using(project(":debugger"))
        optionalParts.forEach { substitute(module("dev.jebol.optional:$it")).using(project(":optional:$it")) }
    }
}
