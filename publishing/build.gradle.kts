plugins {
    base
    `maven-publish`
}

group = "org.jebol"
version = "3.22.5"

val core = rootProject
val desktop = evaluationDependsOn(":desktop")
val web = evaluationDependsOn(":web")
val debugger = evaluationDependsOn(":debugger")
val testTargets = evaluationDependsOn(":test-targets")
EXTENSIONS.forEach { evaluationDependsOn(":extensions:$it") }

val webBuildArchive = tasks.register<Zip>("webBuildArchive") {
    description = "The web build with its extensions, the core's own program, and the page that runs a script"
    archiveBaseName = "jebol-web-build"
    destinationDirectory = layout.buildDirectory.dir("archives")
    from(web.tasks.named("assembleWebBuildWithExtensions")) { into("full") }
    from(web.tasks.named("buildCoreWasmGC")) {
        into("core")
        include("jebol-web.wasm")
    }
    from(web.file("site/runner.html"))
    from(core.file("src/main/resources/org/jebol/fonts/NotoSans-OFL.txt"))
}

val extensionsArchive = tasks.register<Zip>("extensionsArchive") {
    description = "Each extension as it is put beside a jar, in a folder of its name"
    archiveBaseName = "jebol-extensions"
    destinationDirectory = layout.buildDirectory.dir("archives")
    EXTENSIONS.forEach { extension ->
        from(project(":extensions:$extension").tasks.named("assembleExtension")) { into(extension) }
    }
}

publishing {
    publications {
        create<MavenPublication>("jebolCore") {
            artifactId = "jebol-core"
            artifact(desktop.tasks.named("coreJar"))
        }
        create<MavenPublication>("jebolFull") {
            artifactId = "jebol-full"
            artifact(desktop.tasks.named("fullJar"))
        }
        create<MavenPublication>("interpreter") {
            artifactId = "jebol-interpreter"
            artifact(core.tasks.named("jar"))
        }
        create<MavenPublication>("debugger") {
            artifactId = "jebol-debugger"
            artifact(debugger.tasks.named("jar"))
        }
        create<MavenPublication>("webBuild") {
            artifactId = "jebol-web-build"
            artifact(webBuildArchive)
        }
        create<MavenPublication>("extensions") {
            artifactId = "jebol-extensions"
            artifact(extensionsArchive)
        }
        create<MavenPublication>("testTargets") {
            artifactId = "jebol-test-targets"
            artifact(testTargets.tasks.named("jar"))
        }
        mapOf("" to core, "-desktop" to desktop, "-web" to web, "-debugger" to debugger).forEach { (name, owner) ->
            create<MavenPublication>("fixtures$name") {
                artifactId = "jebol$name-test-fixtures"
                artifact(owner.tasks.named("testFixturesJar")) { classifier = null }
            }
        }
    }
    repositories {
        maven {
            name = "jebol"
            url = uri(core.layout.buildDirectory.dir("jebol-repo"))
        }
    }
}

tasks.register("publishJebol") {
    group = "publishing"
    description = "Write what JEBOL gives out into build/jebol-repo, for the dev tools' build and any other to depend on"
    dependsOn("publishAllPublicationsToJebolRepository")
}
