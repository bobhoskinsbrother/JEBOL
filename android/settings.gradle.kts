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

includeBuild("..") {
    dependencySubstitution {
        substitute(module("org.jebol:jebol")).using(project(":"))
        substitute(module("org.jebol:image-codecs")).using(project(":optional:image-codecs"))
        substitute(module("org.jebol:delect")).using(project(":optional:delect"))
        substitute(module("org.jebol:view")).using(project(":optional:view"))
        substitute(module("org.jebol:sqlite")).using(project(":extensions:sqlite"))
        substitute(module("org.jebol:test-targets")).using(project(":test-targets"))
    }
}

include("host", "runtime", "sqlite", "app", "endtoend")
