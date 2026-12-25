plugins {
    distribution
}

val projectsOfTheTools = listOf("dev", "devtools", "devtools-app")
projectsOfTheTools.forEach { evaluationDependsOn(":$it") }

val jebolJars = configurations.create("jebolJars") { isTransitive = false }
val jebolWebBuild = configurations.create("jebolWebBuild") { isTransitive = false }
val jebolDistribution = configurations.create("jebolDistribution") { isTransitive = false }

dependencies {
    jebolJars(jebol("jebol-core"))
    jebolJars(jebol("jebol-full"))
    jebolWebBuild(jebolArchive("jebol-web-build"))
    jebolDistribution(jebolArchive("jebol-distribution"))
}

version = JEBOL_VERSION

tasks.register("putJebolBesideTheTools") {
    description = "The jars the tools start with, in the folder theirs are written to"
    val jars: FileCollection = jebolJars
    val folder = layout.buildDirectory.dir("libs")
    inputs.files(jars)
    outputs.files(listOf("jebol-core", "jebol-full").map { folder.get().file("$it-$JEBOL_VERSION.jar") })
    doLast { jars.forEach { it.copyTo(folder.get().file(it.name).asFile, overwrite = true) } }
}

tasks.register<Sync>("unpackWebBuild") {
    description = "The web build as files, for the tests that serve it"
    from(contentsOf(jebolWebBuild))
    into(layout.buildDirectory.dir("jebol/web"))
}

val vsCodeExtension = tasks.register<Zip>("vsCodeExtension") {
    group = "build"
    description = "The extension that debugs REBOL in VS Code, with its highlighting, as VS Code installs one"
    archiveFileName = "jebol-vscode-$JEBOL_VERSION.vsix"
    destinationDirectory = layout.buildDirectory.dir("editors")
    val packaging = setOf("extension.vsixmanifest", "[Content_Types].xml")
    from("editors/vscode-jebol") {
        include { it.name in packaging }
    }
    into("extension") {
        from("editors/vscode-jebol") {
            exclude { it.name in packaging }
        }
        from("../LICENSE")
        from("editors/Rebol.tmbundle/Syntaxes") {
            into("syntaxes")
        }
    }
}

distributions {
    named("main") {
        distributionBaseName = "jebol-tools"
        contents {
            from(contentsOf(jebolDistribution)) {
                eachFile { path = path.replaceFirst("jebol-$JEBOL_VERSION/", "") }
                includeEmptyDirs = false
            }
            into("lib") {
                from(project(":dev").tasks.named("devJar"))
                from(project(":devtools").tasks.named("devtoolsJar"))
                from(project(":devtools-app").tasks.named("devtoolsAppJar"))
            }
            into("editors") {
                from(vsCodeExtension)
                from("editors") {
                    exclude("vscode-jebol")
                }
            }
        }
    }
}

tasks.installDist {
    destinationDir = layout.buildDirectory.dir("install/jebol-tools").get().asFile
}

val unitStage = listOf("dev", "devtools").map { ":$it:unitTests" }
val functionalStage = projectsOfTheTools.map { ":$it:functionalTests" }
val endToEndStage = projectsOfTheTools.map { ":$it:endToEndTests" }
val windowStage = projectsOfTheTools.map { ":$it:windowTests" }
val stages = listOf(unitStage, functionalStage, endToEndStage, windowStage)

val archiveTestResults = tasks.register<ArchiveTestResults>("archiveTestResults") {
    group = "verification"
    description = "Copy the results into JEBOL's test-history/<timestamp>-tools, with a summary"
    results = layout.buildDirectory.dir("test-results")
    history = layout.projectDirectory.dir("../test-history")
    suites = stages.flatten().map { it.removePrefix(":").replace(Regex(":(.)")) { match -> match.groupValues[1].uppercase() } }
    val asked = gradle.startParameter.taskNames.any { it.removePrefix(":") in setOf("allTests", "check") }
    onlyIf("allTests was asked for") { asked }
    mustRunAfter(stages.flatten())
}

val allTests = tasks.register("allTests") {
    group = "verification"
    description = "Every project's unit, functional and end-to-end suites in stages, then the windows, then the archive"
    dependsOn(stages.flatten())
    finalizedBy(archiveTestResults)
}

tasks.check { dependsOn(allTests) }

gradle.projectsEvaluated {
    stages.zipWithNext().forEach { (earlier, later) ->
        later.forEach { rootProject.tasks.getByPath(it).mustRunAfter(earlier) }
    }
    stages.flatten().forEach { rootProject.tasks.getByPath(it).finalizedBy(archiveTestResults) }
}

val exampleApp = layout.projectDirectory.dir("../examples/an-app-of-ones-own")
val gradleWrapper = layout.projectDirectory.file(
    if (providers.systemProperty("os.name").get().startsWith("Windows")) "gradlew.bat" else "gradlew").asFile.path

fun packageExampleApp(name: String, system: String, task: String) = tasks.register<Exec>(name) {
    group = "build"
    description = "Package examples/an-app-of-ones-own for $system with the plugin, as its own build would"
    dependsOn(":devtools:publishDevtools")
    commandLine(gradleWrapper, "-p", exampleApp.asFile.path, task, "--console=plain")
}

val packageExampleForAndroid = packageExampleApp("packageExampleForAndroid", "Android", "packageAndroid")
val packageExampleForIos = packageExampleApp("packageExampleForIos", "the iOS simulator", "packageIos")

val exampleOnAndroid = tasks.register<Exec>("exampleOnAndroid") {
    group = "verification"
    description = "The packaged example app on the phones named by -Pdevice, driven from outside by JEBOL's own device tests"
    dependsOn(packageExampleForAndroid)
    mustRunAfter(":devtools:androidPhoneTests")
    val apk = exampleApp.file("build/jebol/android/package/org.jebol.example.notes-1.0.0-debug.apk").asFile.path
    commandLine(listOf(gradleWrapper, "-p", layout.projectDirectory.dir("../android").asFile.path, "packagedAppTests",
        "-PpackagedApp=$apk", "--console=plain") + givenOnPhones())
}

fun givenOnPhones() = listOf("device", "hostAddress", "requirementsMustBeMet").mapNotNull { name ->
    providers.gradleProperty(name).orNull?.let { "-P$name=$it" }
}

tasks.register("androidTests") {
    group = "verification"
    description = "Packaging for Android, run --android on -Pphone, and the packaged example app on -Pdevice"
    dependsOn(":devtools:androidPackagingTests", ":devtools:androidPhoneTests", exampleOnAndroid)
}

val runOnSimulator = tasks.register<Exec>("runOnSimulator") {
    group = "verification"
    description = "run --ios in a simulator made for it"
    dependsOn(":devtools:publishDevtools")
    mustRunAfter(":devtools:iosPackagingTests")
    commandLine("bash", layout.projectDirectory.file("../ios/run-dev-tools-in-simulator.sh").asFile.path, gradleWrapper)
}

val exampleOnSimulator = tasks.register<Exec>("exampleOnSimulator") {
    group = "verification"
    description = "The packaged example app in a simulator, driven from outside by JEBOL's own UI tests"
    dependsOn(packageExampleForIos)
    mustRunAfter(runOnSimulator)
    val app = exampleApp.dir("build/jebol/ios/package/org.jebol.example.notes-1.0.0-debug.app").asFile.path
    commandLine(gradleWrapper, "-p", layout.projectDirectory.dir("../ios").asFile.path, "simulatorAppTests",
        "-PpackagedApp=$app", "--console=plain")
}

tasks.register("iosTests") {
    group = "verification"
    description = "On a Mac: packaging for iOS, run --ios, and the packaged example app in a simulator"
    dependsOn(":devtools:iosPackagingTests", runOnSimulator, exampleOnSimulator)
}
