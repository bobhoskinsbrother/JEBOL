plugins {
    base
    `maven-publish`
}

group = "dev.jebol"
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
    from(core.file("src/main/resources/dev/jebol/fonts/NotoSans-OFL.txt"))
    putLicencesBeside(project)
}

val listKnownExtensions = tasks.register("listKnownExtensions") {
    description = "Each extension's name with the systems it runs on"
    val known = EXTENSIONS.sorted().map { (listOf(it) + platformsWithExtension(it)).joinToString(" ") }
    val list = layout.buildDirectory.file("known-extensions.txt")
    inputs.property("known", known)
    outputs.file(list)
    doLast { list.get().asFile.writeText(known.joinToString("\n", postfix = "\n")) }
}

val extensionsArchive = tasks.register<Zip>("extensionsArchive") {
    description = "Each extension as it is put beside a jar, in a folder of its name"
    archiveBaseName = "jebol-extensions"
    destinationDirectory = layout.buildDirectory.dir("archives")
    EXTENSIONS.forEach { extension ->
        from(project(":extensions:$extension").tasks.named("assembleExtension")) { into(extension) }
    }
    from(listKnownExtensions)
}

val androidBuild = gradle.includedBuilds.firstOrNull { it.name == "android" }
val iosBuild = gradle.includedBuilds.firstOrNull { it.name == "ios" }

val androidArchive = androidBuild?.let { android ->
    val modules = listOf("runtime", "host", "debugging", "sqlite")
    tasks.register<Zip>("androidArchive") {
        description = "The Android runtime and host, the debugger's part, the optional parts and SQLite, as an app is packaged with them"
        archiveBaseName = "jebol-android"
        destinationDirectory = layout.buildDirectory.dir("archives")
        dependsOn(modules.map { android.task(":$it:assembleRelease") })
        modules.forEach { module ->
            from(android.projectDir.resolve("$module/build/outputs/aar/$module-release.aar")) {
                into(if (module == "debugging" || module == "sqlite") module else "runtime")
                rename { "jebol-android-$module.aar" }
            }
        }
        from(core.tasks.named("jar")) {
            into("runtime")
            rename { "jebol-interpreter.jar" }
        }
        from(debugger.tasks.named("jar")) { into("debugging") }
        from(project(":extensions:sqlite").tasks.named("jar")) { into("sqlite") }
        PARTS_ON_ANDROID.forEach { part ->
            from(project(":optional:$part").tasks.named("jar")) { into("optional") }
        }
    }
}

val iosArchive = iosBuild?.let { ios ->
    tasks.register<Zip>("iosArchive") {
        description = "The iOS runtime, whole and with the core alone"
        archiveBaseName = "jebol-ios"
        destinationDirectory = layout.buildDirectory.dir("archives")
        dependsOn(ios.task(":assembleRuntime"), ios.task(":assembleCoreRuntime"))
        mapOf("full" to "runtime", "core" to "runtime-core").forEach { (product, folder) ->
            from(ios.projectDir.resolve("build/$folder")) {
                include("JebolRuntime.xcframework/**")
                into(product)
            }
        }
    }
}

publishing {
    publications {
        androidArchive?.let { archive ->
            create<MavenPublication>("android") {
                artifactId = "jebol-android"
                artifact(archive)
            }
        }
        iosArchive?.let { archive ->
            create<MavenPublication>("ios") {
                artifactId = "jebol-ios"
                artifact(archive)
            }
        }
        create<MavenPublication>("distribution") {
            artifactId = "jebol-distribution"
            artifact(desktop.tasks.named("distZip"))
        }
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
