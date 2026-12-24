pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "jebol-android"

val optionalParts = settingsDir.resolve("../optional").listFiles { part -> part.resolve("build.gradle.kts").isFile }!!
    .map { it.name }.sorted() - "midi"
(gradle as ExtensionAware).extra["optionalParts"] = optionalParts

includeBuild("..") {
    dependencySubstitution {
        substitute(module("org.jebol:jebol")).using(project(":"))
        optionalParts.forEach { substitute(module("org.jebol.optional:$it")).using(project(":optional:$it")) }
        substitute(module("org.jebol:debugger")).using(project(":debugger"))
        substitute(module("org.jebol:sqlite")).using(project(":extensions:sqlite"))
        substitute(module("org.jebol:test-targets")).using(project(":test-targets"))
    }
}

include("host", "runtime", "debugging", "sqlite", "app", "endtoend")
