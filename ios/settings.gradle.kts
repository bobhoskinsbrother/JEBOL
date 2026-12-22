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

includeBuild("..") {
    dependencySubstitution {
        substitute(module("org.jebol:jebol")).using(project(":"))
        substitute(module("org.jebol:image-codecs")).using(project(":optional:image-codecs"))
        substitute(module("org.jebol:delect")).using(project(":optional:delect"))
        substitute(module("org.jebol:midi")).using(project(":optional:midi"))
        substitute(module("org.jebol:view")).using(project(":optional:view"))
    }
}
