import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    java
    jacoco
    `maven-publish`
    idea
    id("jebol-suites")
}

idea {
    module {
        excludeDirs.add(file("spikes"))
    }
}

group = "org.jebol"
version = "3.22.5"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(CORE_JAVA)
    }
}

repositories {
    mavenCentral()
}

tasks.jar {
    archiveBaseName = "jebol-interpreter"
}

val writeCoreBuild = tasks.register("writeCoreBuild") {
    val generated = layout.buildDirectory.dir("generated/core-build")
    val revision = if (file(".git").exists()) {
        providers.exec {
            commandLine("git", "rev-parse", "--verify", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.map { it.trim() }
    } else providers.provider { "" }
    val epoch = providers.environmentVariable("SOURCE_DATE_EPOCH").orElse("")
    val level = java.toolchain.languageVersion.map { it.asInt() }
    inputs.dir("src/main")
    inputs.property("revision", revision)
    inputs.property("epoch", epoch)
    inputs.property("javaLevel", level)
    outputs.dir(generated)
    doLast {
        val source = generated.get().file("org/jebol/domain/eval/CoreBuild.java").asFile
        val seconds = epoch.get().ifEmpty { Instant.now().epochSecond.toString() }.toLong()
        val commit = revision.get().takeIf { it.matches(Regex("[0-9a-f]{40,64}")) }.orEmpty()
        source.parentFile.mkdirs()
        source.writeText("""
            package org.jebol.domain.eval;

            final class CoreBuild {
                static final String COMPILER = "javac-${level.get()}";
                static final String TARGET = "java-${level.get()}";
                static final long EPOCH_SECONDS = ${seconds}L;
                static final String REVISION = "$commit";
            }
        """.trimIndent() + "\n")
    }
}

sourceSets.main {
    java.srcDir(writeCoreBuild)
}

(components["java"] as AdhocComponentWithVariants).apply {
    withVariantsFromConfiguration(configurations["testFixturesApiElements"]) { skip() }
    withVariantsFromConfiguration(configurations["testFixturesRuntimeElements"]) { skip() }
}

publishing {
    publications {
        create<MavenPublication>("core") {
            from(components["java"])
        }
    }
    repositories {
        maven {
            name = "devtools"
            url = uri(layout.buildDirectory.dir("devtools-repo"))
        }
    }
}

fun extensionsWithSuite(sourceSet: String) =
    EXTENSIONS.filter { file("extensions/$it/src/$sourceSet").isDirectory }

fun optionalPartsWithSuite(sourceSet: String) =
    OPTIONAL_PARTS.filter { file("optional/$it/src/$sourceSet").isDirectory }

fun optionalResultsName(part: String, suite: String) =
    "optional" + part.replaceFirstChar(Char::uppercase) + suite

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror", "-proc:none"))
}

val functionalTest = sourceSets["functionalTest"]

dependencies {
    "testFixturesApi"(project(":test-targets"))
    listOf("unitTest", "functionalTest", "endToEndTest", "networkTest").forEach { suite ->
        add(sourceSets[suite].runtimeOnlyConfigurationName, testFixtures(project(":desktop")))
    }
}

val classesOnThePhones = files(provider {
    listOf(project, project(":extensions:sqlite")).flatMap { owner ->
        val declared = owner.extensions.getByType<SourceSetContainer>()
        listOf("main", "testFixtures", "functionalTest").mapNotNull { declared.findByName(it)?.output?.classesDirs }
    } + PARTS_ON_ANDROID.flatMap { name ->
        val declared = project(":optional:$name").extensions.getByType<SourceSetContainer>()
        listOf("main", "testFixtures", "functionalTest").map { declared[it].output.classesDirs }
    }
})

val unitTests = tasks.named<Test>("unitTests") {
    jvmArgumentProviders.add(ClassesTheTestsRead(classesOnThePhones, "jebol.classesOnThePhonesDirs"))
    PROJECTS_WITH_SUITES.forEach { path ->
        val inProject = if (path == ":") "" else "$path:"
        dependsOn("${inProject}classes")
        SUITE_SOURCE_SETS.forEach { suite -> dependsOn("$inProject${suite}Classes") }
    }
    PARTS_ON_ANDROID.forEach { name ->
        listOf("classes", "testFixturesClasses", "functionalTestClasses").forEach { dependsOn(":optional:$name:$it") }
    }
    readsAlsoFrom("the editor grammar", fileTree("editors"))
    readsAlsoFrom("the shipped examples", fileTree("examples"))
    readsAlsoFrom(
        "every test source, Android's included, for where each test runs",
        fileTree(".") {
            include("**/src/*Test/**", "**/src/testFixtures/**", "android/endtoend/src/**")
            exclude("**/build/**", "**/.gradle/**", ".claude/**", "rebol3-source/**")
        },
    )
}

val functionalTests = tasks.named<Test>("functionalTests") {
    description = "Tests that build an interpreter and run REBOL through it, Rebol's own suite included"
    readsAlsoFrom(
        "Rebol's own source",
        fileTree("rebol3-source/src/boot"),
        fileTree("rebol3-source/src/modules"),
        fileTree("rebol3-source/src/tests"),
    )
}

writesItsFixtureIndex()

tasks.named<ProcessResources>("processTestFixturesResources") {
    from("examples/an-app-of-ones-own/camera-view.reb") {
        into("examples/an-app-of-ones-own")
    }
    from("examples/gesture-check/gesture-check.reb") {
        into("examples/gesture-check")
    }
    from("examples/r3-gui/main.reb") {
        into("examples/r3-gui")
    }
}

tasks.register<Jar>("functionalTestJar") {
    group = "build"
    description = "The core's functional tests as a jar, for android/ to run on ART"
    archiveBaseName = "jebol-interpreter"
    archiveClassifier = "functional-tests"
    from(functionalTest.output)
}

val heapExhaustionTests = tasks.register<Test>("heapExhaustionTests") {
    description = "The functional tests that run the heap out on purpose, apart, so a heap dump in the others always means something"
    runsTheTestsIn(functionalTest, "heapExhaustionTests", dumpsTheHeapWhenItRunsOut = false)
    useJUnitPlatform { includeTags(TESTS_THAT_EXHAUST_THE_HEAP) }
    maxParallelForks = 1
    mustRunAfter(unitTests)
}

tasks.register<Test>("functionalTestsOnAPhonesHeap") {
    description = "The core's functional tests on the heap a phone gives an app, so waste shows in minutes rather than on a device"
    runsTheTestsIn(functionalTest, "functionalTestsOnAPhonesHeap")
    useJUnitPlatform { excludeTags(TESTS_THAT_EXHAUST_THE_HEAP) }
    maxHeapSize = "256m"
    mustRunAfter(heapExhaustionTests)
}

val checkSpec = tasks.register<Exec>("checkSpec") {
    group = "verification"
    description = "Validate the Allium specifications in spec/"
    commandLine("./scripts/check-spec.sh")
}

abstract class ArchiveTestResults : DefaultTask() {

    @get:Inject
    abstract val fileSystem: FileSystemOperations

    @get:Inject
    abstract val processes: ExecOperations

    @get:Internal
    abstract val results: DirectoryProperty

    @get:Internal
    abstract val history: DirectoryProperty

    @get:Internal
    abstract val suites: ListProperty<String>

    @TaskAction
    fun archive() {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
        val archived = history.get().dir(stamp).asFile
        suites.get().forEach { suite ->
            fileSystem.copy {
                from(results.get().dir(suite))
                exclude("binary/**")
                into(archived.resolve(suite))
            }
        }
        archived.resolve("summary.txt").writeText(summarise(archived))
        logger.lifecycle("Test results archived in {}", archived)
    }

    private fun summarise(archived: File): String {
        val lines = mutableListOf("commit ${readCommit()}")
        var earliestStart = Long.MAX_VALUE
        var latestEnd = Long.MIN_VALUE
        suites.get().forEach { suite ->
            val reports = archived.resolve(suite).listFiles { file -> file.name.endsWith(".xml") }.orEmpty()
            var tests = 0
            var failed = 0
            var skipped = 0
            var seconds = 0.0
            var suiteStart = Long.MAX_VALUE
            var suiteEnd = Long.MIN_VALUE
            reports.forEach { report ->
                val suiteElement = DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder().parse(report).documentElement
                tests += suiteElement.getAttribute("tests").toInt()
                failed += suiteElement.getAttribute("failures").toInt() + suiteElement.getAttribute("errors").toInt()
                skipped += suiteElement.getAttribute("skipped").toInt()
                val took = suiteElement.getAttribute("time").toDouble()
                seconds += took
                val started = Instant.parse(suiteElement.getAttribute("timestamp")).toEpochMilli()
                suiteStart = minOf(suiteStart, started)
                suiteEnd = maxOf(suiteEnd, started + (took * 1000).toLong())
            }
            earliestStart = minOf(earliestStart, suiteStart)
            latestEnd = maxOf(latestEnd, suiteEnd)
            val wall = if (reports.isEmpty()) "not run" else formatMinutes(suiteEnd - suiteStart)
            lines += "$suite: ${reports.size} classes, $tests tests, $failed failed, $skipped skipped, " +
                "wall $wall, summed ${"%.0f".format(seconds)}s"
            val jvmEvidence = archived.resolve(suite).resolve("jvm")
            val heapDumps = jvmEvidence.listFiles { file -> file.name.endsWith(".hprof") }.orEmpty().size
            val crashLogs = jvmEvidence.listFiles { file -> file.name.startsWith("hs_err") }.orEmpty().size
            if (heapDumps + crashLogs > 0) {
                lines += "jvm evidence for $suite: $heapDumps heap dumps and $crashLogs JVM crash logs in $suite/jvm"
            }
        }
        if (latestEnd > earliestStart) {
            lines += "tests wall, first class started to last class finished: ${formatMinutes(latestEnd - earliestStart)}"
        }
        return lines.joinToString("\n", postfix = "\n")
    }

    private fun formatMinutes(milliseconds: Long): String =
        "${milliseconds / 60_000}m${(milliseconds / 1000) % 60}s"

    private fun readCommit(): String {
        val given = System.getenv("JEBOL_COMMIT")
        if (!given.isNullOrBlank()) return given
        val head = ByteArrayOutputStream()
        processes.exec {
            commandLine("git", "rev-parse", "--short", "HEAD")
            standardOutput = head
            isIgnoreExitValue = true
        }
        val changed = ByteArrayOutputStream()
        processes.exec {
            commandLine("git", "status", "--porcelain")
            standardOutput = changed
            isIgnoreExitValue = true
        }
        val uncommitted = if (changed.toString().isBlank()) "" else " with uncommitted changes"
        return head.toString().trim() + uncommitted
    }
}

val unitStage = listOf(":unitTests", ":desktop:unitTests", ":web:unitTests", ":debugger:unitTests", ":dev:unitTests",
    ":devtools:unitTests") +
    extensionsWithSuite("unitTest").map { ":extensions:$it:unitTests" } +
    optionalPartsWithSuite("unitTest").map { ":optional:$it:unitTests" }
val functionalStage = listOf(":functionalTests", ":heapExhaustionTests", ":desktop:functionalTests",
    ":web:functionalTests", ":debugger:functionalTests", ":dev:functionalTests", ":devtools:functionalTests",
    ":devtools-app:functionalTests") +
    extensionsWithSuite("functionalTest").map { ":extensions:$it:functionalTests" } +
    optionalPartsWithSuite("functionalTest").map { ":optional:$it:functionalTests" }
val endToEndStage = listOf(":endToEndTests", ":desktop:endToEndTests", ":web:endToEndTests",
    ":dev:endToEndTests", ":devtools:endToEndTests", ":devtools-app:endToEndTests") +
    extensionsWithSuite("endToEndTest").map { ":extensions:$it:endToEndTests" } +
    optionalPartsWithSuite("endToEndTest").map { ":optional:$it:endToEndTests" }
val windowStage = listOf(":desktop:desktopWindowTests", ":dev:windowTests", ":devtools:windowTests",
    ":devtools-app:windowTests")
val gateStages = listOf(unitStage, functionalStage, endToEndStage, windowStage)
val gateTasks = gateStages.flatten()

val gateSuites = listOf("unitTests", "desktopUnitTests", "webUnitTests",
    "functionalTests", "heapExhaustionTests", "desktopFunctionalTests", "webFunctionalTests",
    "endToEndTests", "desktopEndToEndTests", "webEndToEndTests", "desktopWindowTests",
    "debuggerUnitTests", "debuggerFunctionalTests",
    "devUnitTests", "devFunctionalTests", "devEndToEndTests", "devWindowTests",
    "devtoolsUnitTests", "devtoolsFunctionalTests", "devtoolsEndToEndTests", "devtoolsWindowTests",
    "devtools-appFunctionalTests", "devtools-appEndToEndTests", "devtools-appWindowTests") +
    extensionsWithSuite("unitTest").map { "${it}UnitTests" } +
    extensionsWithSuite("functionalTest").map { "${it}FunctionalTests" } +
    extensionsWithSuite("endToEndTest").map { "${it}EndToEndTests" } +
    optionalPartsWithSuite("unitTest").map { optionalResultsName(it, "UnitTests") } +
    optionalPartsWithSuite("functionalTest").map { optionalResultsName(it, "FunctionalTests") } +
    optionalPartsWithSuite("endToEndTest").map { optionalResultsName(it, "EndToEndTests") }

val gateWasAskedFor = gradle.startParameter.taskNames
    .map { it.removePrefix(":") }
    .any { it in setOf("allTests", "test", "check") }

val archiveTestResults = tasks.register<ArchiveTestResults>("archiveTestResults") {
    group = "verification"
    description = "Copy the gate's test results into test-history/<timestamp>, with a summary, so a later run cannot overwrite them"
    results = layout.buildDirectory.dir("test-results")
    history = layout.projectDirectory.dir("test-history")
    suites = gateSuites
    val asked = gateWasAskedFor
    onlyIf("the gate was asked for") { asked }
    gateTasks.forEach { mustRunAfter(it) }
}

val allTests = tasks.register("allTests") {
    group = "verification"
    description = "The spec check, then every project's unit, functional and end-to-end suites in stages, " +
        "then the desktop's window, then archiveTestResults"
    dependsOn(checkSpec)
    dependsOn(gateTasks)
    finalizedBy(archiveTestResults)
}

tasks.register("optionalPartsFunctionalTests") {
    group = "verification"
    description = "The functional suite of every optional part, for a machine that does not run allTests"
    dependsOn(optionalPartsWithSuite("functionalTest").map { ":optional:$it:functionalTests" })
}

tasks.register("extensionsFunctionalTests") {
    group = "verification"
    description = "The functional suite of every extension, for a machine that does not run allTests"
    dependsOn(EXTENSIONS.map { ":extensions:$it:functionalTests" })
}

gradle.projectsEvaluated {
    gateStages.zipWithNext().forEach { (earlier, later) ->
        later.forEach { laterTask ->
            rootProject.tasks.findByPath(laterTask)?.mustRunAfter(earlier)
        }
    }
    rootProject.tasks.findByPath(":unitTests")?.mustRunAfter(checkSpec)
    gateTasks.forEach { suite -> rootProject.tasks.findByPath(suite)?.finalizedBy(archiveTestResults) }
}

tasks.test {
    description = "The same as allTests"
    dependsOn(allTests)
}

tasks.check {
    description = "The same as allTests"
    dependsOn(allTests)
}

tasks.jacocoTestReport {
    dependsOn(unitTests, functionalTests, heapExhaustionTests)
    executionData(unitTests.get(), functionalTests.get(), heapExhaustionTests.get())
    reports {
        xml.required = true
        html.required = true
    }
}

val checkCoreForAndroid = tasks.register<Exec>("checkCoreForAndroid") {
    group = "verification"
    description = "Fails if the core or the debugger reaches anything Android 13 lacks or any class they do not carry"
    val script = layout.projectDirectory.file("scripts/AndroidApiGaps.java").asFile
    val report = layout.projectDirectory.file("scripts/android-api-gaps.txt").asFile
    val coreJar = tasks.jar.flatMap { it.archiveFile }
    val debuggerClasses = layout.projectDirectory.dir("debugger/build/classes/java/main")
    val androidSdk = providers.environmentVariable("ANDROID_HOME")
        .orElse(providers.systemProperty("user.home").map { "$it/Android/Sdk" })
    val platform = androidSdk.map { file("$it/platforms/android-33/android.jar") }
    inputs.file(platform)
    inputs.file(coreJar)
    dependsOn(":debugger:classes")
    inputs.dir(debuggerClasses)
    inputs.file(script)
    outputs.file(report)
    executable(
        javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
            .get().executablePath.asFile.path,
    )
    args(
        script.path, "--fail-on-gaps", "--report", report.path,
        coreJar.get().asFile.path, debuggerClasses.asFile.path, platform.get().path,
    )
}

allprojects {
    tasks.withType<Test>().configureEach {
        mustRunAfter(checkCoreForAndroid)
    }
}
