plugins {
    `java-gradle-plugin`
    id("com.gradle.plugin-publish") version "2.2.1"
}

evaluationDependsOn(":devtools")

val tools = rootProject
val devtools = project(":devtools")
val devtoolsMain = devtools.extensions.getByType<SourceSetContainer>()["main"]
val releasedJar = providers.gradleProperty("releasedJar")
val carriedJar = configurations.create("carriedJar")
val writtenTo = tools.layout.buildDirectory.dir("plugin-release")

dependencies {
    carriedJar(if (releasedJar.isPresent) files(releasedJar) else files(devtools.tasks.named("devtoolsJar")))
}

group = "dev.jebol"
version = JEBOL_RELEASE
base.archivesName = "jebol-devtools"

gradlePlugin {
    website = "https://jebol.dev"
    vcsUrl = "https://github.com/bobhoskinsbrother/JEBOL"
    plugins {
        create("jebolDevtools") {
            id = "dev.jebol.devtools"
            implementationClass = "dev.jebol.devtools.gradle.JebolDevtoolsPlugin"
            displayName = "JEBOL's dev tools"
            description = "Runs an app written in REBOL, and packages it for the web, Linux, macOS, Windows, Android and iOS"
            tags = listOf("rebol", "jebol", "packaging", "android", "ios", "web", "installer")
        }
    }
}

tasks.jar {
    from(contentsOf(carriedJar)) {
        exclude("META-INF/MANIFEST.MF", "META-INF/gradle-plugins/**")
    }
    from(devtoolsMain.output) {
        include("dev/jebol/devtools/gradle/**")
    }
}

tasks.withType<Jar>().named { it == "sourcesJar" }.configureEach {
    from(devtoolsMain.allJava)
}

publishing {
    repositories {
        maven {
            name = "release"
            url = uri(writtenTo)
        }
    }
}

afterEvaluate {
    publishing.publications.withType<MavenPublication>().named("pluginMaven") {
        artifactId = "jebol-devtools"
    }
}

val emptyRelease = tasks.register<Delete>("emptyRelease") {
    description = "Take out of build/plugin-release what an earlier build wrote"
    delete(writtenTo)
}

tasks.withType<PublishToMavenRepository>().configureEach {
    dependsOn(emptyRelease)
}

tasks.register("writePlugin") {
    group = "publishing"
    description = "The Gradle plugin as the Plugin Portal is given it, in build/plugin-release. -PreleasedJar names the jar it is made of"
    dependsOn("publishAllPublicationsToReleaseRepository")
}
