plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "jebol-tools"

if (providers.gradleProperty("publishJebolFirst").isPresent) {
    val jebol = settingsDir.parentFile
    val isWindows = providers.systemProperty("os.name").get().startsWith("Windows")
    val gradle = if (isWindows) listOf("cmd", "/c", "$jebol\\gradlew.bat") else listOf("$jebol/gradlew")
    val cache = if (startParameter.isBuildCacheEnabled) "--build-cache" else "--no-build-cache"
    val publishing = providers.exec {
        commandLine(gradle + listOf("-p", jebol.path, "publishJebol", "--console=plain", cache))
        isIgnoreExitValue = true
    }
    if (publishing.result.get().exitValue != 0) {
        throw GradleException("JEBOL was not published, so there is nothing to build the tools from:\n" +
            publishing.standardOutput.asText.get() + publishing.standardError.asText.get())
    }
}

val jebolRepository = providers.gradleProperty("jebolRepository").getOrElse("../build/jebol-repo")

dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository {
                maven {
                    name = "jebol"
                    url = uri(settingsDir.resolve(jebolRepository))
                }
            }
            filter { includeGroup("dev.jebol") }
        }
        mavenCentral()
    }
}

include("dev", "devtools", "devtools-app", "gradle-plugin")
