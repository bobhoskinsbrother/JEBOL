import java.io.ByteArrayOutputStream
import javax.inject.Inject

plugins {
    java
    id("org.teavm") version "0.17.1"
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}

val webTeavmSources = layout.projectDirectory.dir("../web/src/teavm/java")

sourceSets {
    main {
        java {
            srcDir(webTeavmSources)
            include("org/jebol/ios/**", "org/teavm/classlib/**", "org/jebol/adapter/web/EveryLibraryResource.java",
                    "org/jebol/adapter/web/Utf8EncoderKeepsSurrogatePairsWhole.java")
        }
        resources.srcDir(layout.buildDirectory.dir("generated/resource-list"))
    }
    create("jvm") {
        compileClasspath += sourceSets.main.get().output
        runtimeClasspath += sourceSets.main.get().output
    }
}

@Suppress("UNCHECKED_CAST")
val optionalParts = (gradle as ExtensionAware).extra["optionalParts"] as List<String>

dependencies {
    implementation("org.jebol:jebol:3.22.5")
    implementation("org.jebol:debugger:3.22.5")
    optionalParts.forEach { implementation("org.jebol.optional:$it:3.22.5") }
    compileOnly("org.teavm:teavm-classlib:0.17.1")
    compileOnly("org.teavm:teavm-core:0.17.1")
    compileOnly("org.teavm:teavm-extension-spi:0.17.1")
    compileOnly("org.teavm:teavm-interop:0.17.1")
    compileOnly("org.jetbrains:annotations:24.1.0")
    "jvmImplementation"("org.jebol:jebol:3.22.5")
    optionalParts.forEach { "jvmRuntimeOnly"("org.jebol.optional:$it:3.22.5") }
    "jvmImplementation"(testFixtures("org.jebol:jebol:3.22.5"))
    "jvmCompileOnly"("org.teavm:teavm-interop:0.17.1")
}

teavm {
    c {
        mainClass.set("org.jebol.ios.RunScript")
        asyncEnabled.set(false)
        obfuscated.set(false)
        minHeapSize.set(1)
        maxHeapSize.set(1536)
    }
}

val libraryRoots = (listOf("../src/main/resources") + optionalParts.map { "../optional/$it/src/main/resources" })
    .map { layout.projectDirectory.dir(it) }

fun registerResourceList(name: String, folder: String, roots: List<Directory>) = tasks.register(name) {
    group = "build"
    description = "List the library files a native build must carry"
    val libraryByRoot = roots.associate { it.asFile to fileTree(it.dir("org/jebol")) }
    inputs.files(libraryByRoot.values).withPropertyName("libraryFiles")
    val list = layout.buildDirectory.file("generated/$folder/jebol-resources.txt")
    outputs.file(list)
    doLast {
        list.get().asFile.parentFile.mkdirs()
        list.get().asFile.writeText(libraryByRoot
            .flatMap { (root, library) -> library.files.map { it.relativeTo(root).invariantSeparatorsPath } }
            .sorted()
            .joinToString("\n"))
    }
}

val writeResourceList = registerResourceList("writeResourceList", "resource-list", libraryRoots)
val writeCoreResourceList = registerResourceList("writeCoreResourceList", "resource-list-core", libraryRoots.take(1))

tasks.named("processResources") {
    dependsOn(writeResourceList)
}

val generatedC = layout.buildDirectory.dir("generated/teavm/c")
val generatedCoreC = layout.buildDirectory.dir("generated/teavm-core/c")

val theCoreBuild = gradle.includedBuilds.single { it.name != "ios" }
val partsWhoseCodeThisBuildCalls = listOf("image-codecs").map { part ->
    files(theCoreBuild.projectDir.resolve("optional/$part/build/classes/java/main")) {
        builtBy(theCoreBuild.task(":optional:$part:classes"))
    }
}

val generateCoreC = tasks.register<org.teavm.gradle.tasks.GenerateCTask>("generateCoreC") {
    group = "build"
    description = "Compile the interpreter to C with no optional part, for an app that runs on the core"
    dependsOn(writeCoreResourceList)
    val full = tasks.named<org.teavm.gradle.tasks.GenerateCTask>("generateC")
    val partsFolder = theCoreBuild.projectDir.resolve("optional").toPath()
    classpath.from(layout.buildDirectory.dir("generated/resource-list-core"))
    classpath.from(files(full.map { it.classpath }).filter { !it.toPath().startsWith(partsFolder) })
    classpath.from(partsWhoseCodeThisBuildCalls)
    mainClass.set(full.flatMap { it.mainClass })
    targetFileName.set(full.flatMap { it.targetFileName })
    asyncEnabled.set(full.flatMap { it.asyncEnabled })
    obfuscated.set(full.flatMap { it.obfuscated })
    minHeapSize.set(full.flatMap { it.minHeapSize })
    maxHeapSize.set(full.flatMap { it.maxHeapSize })
    heapDump.set(full.flatMap { it.heapDump })
    shortFileNames.set(full.flatMap { it.shortFileNames })
    debugInformation.set(full.flatMap { it.debugInformation })
    optimization.set(full.flatMap { it.optimization })
    fastGlobalAnalysis.set(full.flatMap { it.fastGlobalAnalysis })
    assertionsRemoved.set(full.flatMap { it.assertionsRemoved })
    outOfProcess.set(full.flatMap { it.outOfProcess })
    processMemory.set(full.flatMap { it.processMemory })
    daemonClasspath.from(full.map { it.daemonClasspath })
    outputDir.set(generatedCoreC.map { it.asFile })
    mustRunAfter(full)
}

val nativeBinary = layout.buildDirectory.file("native/jebol")
val compileJobs = providers.gradleProperty("compileJobs").orElse("8")

val simulatorBinary = layout.buildDirectory.file("simulator/jebol")
val deviceBinary = layout.buildDirectory.file("device/jebol")

val coreNativeBinary = layout.buildDirectory.file("native-core/jebol")
val coreSimulatorBinary = layout.buildDirectory.file("simulator-core/jebol")
val coreDeviceBinary = layout.buildDirectory.file("device-core/jebol")

fun compileTask(name: String, what: String, binary: Provider<RegularFile>, target: String,
        generator: String = "generateC", generated: Provider<Directory> = generatedC) =
    tasks.register<Exec>(name) {
        group = "build"
        description = "Compile TeaVM's C one file at a time into $what"
        dependsOn(generator)
        inputs.dir(generated)
        inputs.dir("src/main/c")
        inputs.file("compile-c.sh")
        outputs.file(binary)
        outputs.file(binary.map { file(it.asFile.absolutePath + ".a") })
        commandLine(
            "bash", file("compile-c.sh").absolutePath,
            generated.get().asFile.absolutePath,
            file("src/main/c").absolutePath,
            binary.get().asFile.absolutePath,
            compileJobs.get(),
            target
        )
    }

val compileNative = compileTask("compileNative", "a native program for this machine", nativeBinary, "this-machine")
val compileSimulator = compileTask("compileSimulator", "a program for the iOS simulator", simulatorBinary, "simulator")
val compileDevice = compileTask("compileDevice", "a native archive for an iOS device", deviceBinary, "device")

compileTask("compileCoreNative", "the core as a native program for this machine", coreNativeBinary, "this-machine",
        "generateCoreC", generatedCoreC)
val compileCoreSimulator = compileTask("compileCoreSimulator", "the core for the iOS simulator", coreSimulatorBinary,
        "simulator", "generateCoreC", generatedCoreC)
val compileCoreDevice = compileTask("compileCoreDevice", "the core as an archive for an iOS device", coreDeviceBinary,
        "device", "generateCoreC", generatedCoreC)

tasks.register<Exec>("compileSimulatorApp") {
    group = "build"
    description = "Build the unsigned SwiftUI app for the iOS simulator"
    dependsOn(compileSimulator)
    inputs.dir("app")
    inputs.dir("runtime")
    inputs.dir("../examples/r3-gui")
    inputs.file(simulatorBinary.map { file(it.asFile.absolutePath + ".a") })
    val derived = layout.buildDirectory.dir("app-simulator")
    outputs.dir(derived.map { it.dir("Build/Products/Debug-iphonesimulator/Jebol.app") })
    commandLine("xcodebuild", "-project", file("app/Jebol.xcodeproj").absolutePath,
            "-scheme", "Jebol", "-configuration", "Debug", "-sdk", "iphonesimulator",
            "-destination", "generic/platform=iOS Simulator", "-derivedDataPath", derived.get().asFile.absolutePath,
            "CODE_SIGNING_ALLOWED=NO", "JEBOL_NATIVE_LIBRARY=" + simulatorBinary.get().asFile.absolutePath + ".a", "build")
}

tasks.register<Exec>("compileDeviceApp") {
    group = "build"
    description = "Build an unsigned ARM64 iOS app without a signing identity"
    dependsOn(compileDevice)
    inputs.dir("app")
    inputs.dir("runtime")
    inputs.dir("../examples/r3-gui")
    inputs.file(deviceBinary.map { file(it.asFile.absolutePath + ".a") })
    val derived = layout.buildDirectory.dir("app-device")
    outputs.dir(derived.map { it.dir("Build/Products/Release-iphoneos/Jebol.app") })
    commandLine("xcodebuild", "-project", file("app/Jebol.xcodeproj").absolutePath,
            "-scheme", "Jebol", "-configuration", "Release", "-sdk", "iphoneos",
            "-destination", "generic/platform=iOS", "-derivedDataPath", derived.get().asFile.absolutePath,
            "CODE_SIGNING_ALLOWED=NO", "JEBOL_NATIVE_LIBRARY=" + deviceBinary.get().asFile.absolutePath + ".a", "build")
    val shippedInfo = derived.map { it.file("Build/Products/Release-iphoneos/Jebol.app/Info.plist").asFile }
    doLast {
        val reading = ProcessBuilder("plutil", "-extract", "UIBackgroundModes", "json", "-o", "-",
                shippedInfo.get().absolutePath).redirectErrorStream(true).start()
        val modes = reading.inputStream.bufferedReader().readText()
        check(reading.waitFor() == 0 && modes.contains("fetch")) { "the shipped Info.plist's background modes: $modes" }
        check(!modes.contains("audio")) { "the shipped app declares audio, which only the tests' build may: $modes" }
    }
}

fun registerRuntime(name: String, folder: String, forSimulator: TaskProvider<Exec>, simulator: Provider<RegularFile>,
        forDevice: TaskProvider<Exec>, device: Provider<RegularFile>) = tasks.register<Exec>(name) {
    group = "build"
    description = "Assemble a JebolRuntime.xcframework, the simulator's and a device's, which an app of one's own links"
    dependsOn(forSimulator, forDevice)
    inputs.dir("app")
    inputs.dir("runtime")
    inputs.file("assemble-runtime.sh")
    inputs.file(simulator.map { file(it.asFile.absolutePath + ".a") })
    inputs.file(device.map { file(it.asFile.absolutePath + ".a") })
    val framework = layout.buildDirectory.dir("$folder/JebolRuntime.xcframework")
    outputs.dir(framework)
    commandLine("bash", file("assemble-runtime.sh").absolutePath, file("app/Jebol.xcodeproj").absolutePath,
            simulator.get().asFile.absolutePath + ".a", device.get().asFile.absolutePath + ".a",
            framework.get().asFile.absolutePath)
}

registerRuntime("assembleRuntime", "runtime", compileSimulator, simulatorBinary, compileDevice, deviceBinary)
registerRuntime("assembleCoreRuntime", "runtime-core", compileCoreSimulator, coreSimulatorBinary,
        compileCoreDevice, coreDeviceBinary)

val stageRecords = layout.buildDirectory.dir("ios-stages")

fun timedStage(name: String, vararg command: String): List<String> =
    listOf("bash", file("timed-stage.sh").absolutePath, stageRecords.get().file(name).asFile.absolutePath) + command

abstract class PackageTheExampleApp @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Internal
    abstract val gradleExecutable: Property<String>

    @get:Internal
    abstract val coreBuild: DirectoryProperty

    @get:Internal
    abstract val exampleApp: DirectoryProperty

    @TaskAction
    fun packageIt() {
        listOf(coreBuild.get().asFile to ":devtools:publishDevtools", exampleApp.get().asFile to "packageIos")
                .forEach { (where, task) ->
            val output = ByteArrayOutputStream()
            val result = exec.exec {
                executable = gradleExecutable.get()
                workingDir = where
                args(task, "--console=plain")
                standardOutput = output
                errorOutput = output
                isIgnoreExitValue = true
            }
            if (result.exitValue != 0) {
                throw GradleException("$task in $where failed:\n$output")
            }
        }
    }
}

val examplesFolder = layout.projectDirectory.dir("../examples/an-app-of-ones-own")
val examplesApp = examplesFolder.dir("build/jebol/ios/package/org.jebol.example.notes-1.0.0-debug.app")

val packageTheExampleApp = tasks.register<PackageTheExampleApp>("packageTheExampleApp") {
    group = "build"
    description = "Package examples/an-app-of-ones-own for the simulator with jebol-devtools, as its own build would"
    gradleExecutable = gradle.gradleHomeDir!!.resolve("bin/gradle").path
    coreBuild = layout.projectDirectory.dir("..")
    exampleApp = examplesFolder
    outputs.dir(examplesApp)
    outputs.upToDateWhen { false }
}

tasks.register<Exec>("showInSimulator") {
    group = "application"
    description = "Install JEBOL and the packaged example app in a simulator left open on the Mac's screen, the example in front"
    dependsOn("compileSimulatorApp", packageTheExampleApp)
    outputs.upToDateWhen { false }
    commandLine("bash", file("show-in-simulator.sh").absolutePath,
            layout.buildDirectory.dir("app-simulator/Build/Products/Debug-iphonesimulator/Jebol.app").get().asFile.absolutePath,
            examplesApp.asFile.absolutePath)
}

val iosPackagingTests = tasks.register<Exec>("iosPackagingTests") {
    group = "verification"
    description = "jebol-devtools' packageIos over a test app, run by the core build, which carries the iOS runtime"
    outputs.upToDateWhen { false }
    commandLine(timedStage("iosPackagingTests", gradle.gradleHomeDir!!.resolve("bin/gradle").path,
            "-p", layout.projectDirectory.dir("..").asFile.absolutePath, ":devtools:iosPackagingTests", "--console=plain"))
}

val simulatorAppTests = tasks.register<Exec>("simulatorAppTests") {
    group = "verification"
    description = "Test the Swift bridge and drive the unsigned app in a temporary iOS simulator"
    dependsOn(compileSimulator, "writeParityScenes", packageTheExampleApp)
    inputs.dir("app")
    inputs.dir("runtime")
    inputs.dir("../examples/r3-gui")
    inputs.files("with-simulator.sh", "run-app-in-simulator.sh")
    val certificates = layout.projectDirectory.dir("../src/testFixtures/resources/org/jebol/tls")
    inputs.dir(certificates)
    val webBuild = layout.projectDirectory.dir("../build/generated/teavm/wasm-gc")
    inputs.dir(webBuild)
    val runnerPage = layout.projectDirectory.file("../web/site/runner.html")
    val siteApp = layout.projectDirectory.dir("../android/endtoend/host-site")
    inputs.files(runnerPage)
    inputs.dir(siteApp)
    environment("JEBOL_ONLY_TESTING", providers.gradleProperty("onlyTesting").getOrElse(""))
    val results = layout.projectDirectory.dir("../build/test-results/iosApp")
    outputs.dir(results)
    outputs.upToDateWhen { false }
    commandLine(timedStage("simulatorAppTests", "bash", file("run-app-in-simulator.sh").absolutePath,
            simulatorBinary.get().asFile.absolutePath + ".a", results.asFile.absolutePath,
            certificates.asFile.absolutePath, webBuild.asFile.absolutePath, runnerPage.asFile.absolutePath,
            siteApp.asFile.absolutePath, examplesApp.asFile.absolutePath))
}

val simulatorReloadTests = tasks.register<Exec>("simulatorReloadTests") {
    group = "verification"
    description = "jebol-devtools' runApp --ios in the app tests' simulator, run by the core build"
    mustRunAfter(iosPackagingTests, simulatorAppTests)
    outputs.upToDateWhen { false }
    commandLine(timedStage("simulatorReloadTests", "bash", file("run-dev-tools-in-simulator.sh").absolutePath,
            gradle.gradleHomeDir!!.resolve("bin/gradle").path))
}

val drawingExpectation = layout.buildDirectory.file("generated/drawing/drawing-expected.h")

val writeDrawingExpectation = tasks.register<JavaExec>("writeDrawingExpectation") {
    group = "verification"
    description = "Paint the engine check's drawing on the JVM, as the bytes the native bridge must send"
    val script = layout.projectDirectory.file("src/runtimeTest/drawing.reb")
    classpath = sourceSets["jvm"].runtimeClasspath
    mainClass.set("org.jebol.ios.WriteDrawingExpectation")
    inputs.file(script)
    outputs.file(drawingExpectation)
    args(script.asFile.absolutePath, drawingExpectation.get().asFile.absolutePath)
}

val parityScenes = layout.buildDirectory.dir("generated/parity")

val writeParityScenes = tasks.register<JavaExec>("writeParityScenes") {
    group = "verification"
    description = "Write the parity scenes and Java2D's pictures of them for the app's rendering tests"
    classpath = sourceSets["jvm"].runtimeClasspath
    mainClass.set("org.jebol.ios.WriteParityScenes")
    outputs.dir(parityScenes)
    args(parityScenes.get().asFile.absolutePath)
}

val nativeRuntimeChecks = layout.buildDirectory.file("native/gc-bounds")
val simulatorRuntimeChecks = layout.buildDirectory.file("simulator/gc-bounds")
val nativeEngineChecks = layout.buildDirectory.file("native/engine-checks")
val simulatorEngineChecks = layout.buildDirectory.file("simulator/engine-checks")
val nativeCollectingOften = layout.buildDirectory.file("native/collecting-often")
val simulatorCollectingOften = layout.buildDirectory.file("simulator/collecting-often")

fun compileRuntimeChecksTask(name: String, binary: Provider<RegularFile>, engineChecks: Provider<RegularFile>,
                             collectingOften: Provider<RegularFile>, compiled: TaskProvider<Exec>,
                             program: Provider<RegularFile>, target: String) =
    tasks.register<Exec>(name) {
        group = "verification"
        description = "Compile checks of the generated native runtime"
        dependsOn(compiled, writeDrawingExpectation)
        inputs.dir(generatedC)
        inputs.dir("src/runtimeTest/c")
        inputs.file(drawingExpectation)
        inputs.dir("src/main/c")
        inputs.files("compile-runtime-checks.sh", "unheld-allocations.py")
        inputs.file(program.map { file(it.asFile.absolutePath + ".a") })
        outputs.file(binary)
        outputs.file(engineChecks)
        outputs.file(collectingOften)
        commandLine("bash", file("compile-runtime-checks.sh").absolutePath,
                generatedC.get().asFile.absolutePath, binary.get().asFile.absolutePath, target,
                program.get().asFile.absolutePath + ".a", drawingExpectation.get().asFile.parentFile.absolutePath)
    }

val compileNativeRuntimeChecks = compileRuntimeChecksTask("compileNativeRuntimeChecks", nativeRuntimeChecks,
        nativeEngineChecks, nativeCollectingOften, compileNative, nativeBinary, "this-machine")
val compileSimulatorRuntimeChecks = compileRuntimeChecksTask("compileSimulatorRuntimeChecks", simulatorRuntimeChecks,
        simulatorEngineChecks, simulatorCollectingOften, compileSimulator, simulatorBinary, "simulator")

tasks.register<Exec>("nativeRuntimeTests") {
    group = "verification"
    description = "Run the native runtime checks without Rebol's suite"
    dependsOn(compileNativeRuntimeChecks)
    commandLine("bash", file("run-runtime-checks.sh").absolutePath,
            nativeRuntimeChecks.get().asFile.absolutePath, nativeEngineChecks.get().asFile.absolutePath,
            nativeCollectingOften.get().asFile.absolutePath)
}

tasks.register<Exec>("simulatorRuntimeTests") {
    group = "verification"
    description = "Run the native runtime checks in a temporary iOS simulator without Rebol's suite"
    dependsOn(compileSimulatorRuntimeChecks)
    commandLine("bash", file("run-suite-in-simulator.sh").absolutePath,
            "--runtime-checks", simulatorRuntimeChecks.get().asFile.absolutePath,
            simulatorEngineChecks.get().asFile.absolutePath, simulatorCollectingOften.get().asFile.absolutePath)
}

tasks.register<Exec>("simulatorTlsTests") {
    group = "verification"
    description = "Run the TLS checks in a temporary iOS simulator: a server and its client, two refusals and an upgrade"
    dependsOn(compileSimulator)
    val certificates = layout.projectDirectory.dir("../src/testFixtures/resources/org/jebol/tls")
    val checks = layout.projectDirectory.dir("../src/testFixtures/resources/tls/whole-connection")
    inputs.file(simulatorBinary)
    inputs.dir(certificates)
    inputs.dir(checks)
    inputs.files("run-tls-checks.sh", "with-simulator.sh")
    commandLine(timedStage("simulatorTlsTests", "bash", file("run-tls-checks.sh").absolutePath,
            simulatorBinary.get().asFile.absolutePath, certificates.asFile.absolutePath, checks.asFile.absolutePath))
}

val rebolTests = layout.projectDirectory.dir("../rebol3-source/src/tests")

fun suiteTask(name: String, where: String, compile: TaskProvider<Exec>, binary: Provider<RegularFile>,
               compileChecks: TaskProvider<Exec>, checks: Provider<RegularFile>,
               engineChecks: Provider<RegularFile>, collectingOften: Provider<RegularFile>, runner: String) =
    tasks.register<Exec>(name) {
        group = "verification"
        description = "Run Rebol's suite through its own harness $where and on the JVM, and require the same output"
        dependsOn(compile, compileChecks, "jvmClasses")
        val jvmClasspath = sourceSets["jvm"].runtimeClasspath
        inputs.files(jvmClasspath)
        inputs.file(binary)
        inputs.file(checks)
        inputs.file(engineChecks)
        inputs.file(collectingOften)
        inputs.file("src/runtimeTest/collecting-often.reb")
        inputs.file("differs-natively.txt")
        inputs.files("run-suite.sh", "run-runtime-checks.sh", "with-simulator.sh", runner)
        inputs.dir(rebolTests)
        inputs.dir("../src/testFixtures/resources/rebol-suite")
        val results = layout.buildDirectory.dir(name.replace(Regex("([A-Z])"), "-$1").lowercase())
        outputs.dir(results)
        val javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
        doFirst {
            environment("JEBOL_JAVA", javaLauncher.get().executablePath.asFile.absolutePath)
            environment("JEBOL_JVM_CLASSPATH", jvmClasspath.asPath)
        }
        commandLine(timedStage(
            name,
            "bash", file(runner).absolutePath,
            binary.get().asFile.absolutePath,
            rebolTests.asFile.absolutePath,
            file("differs-natively.txt").absolutePath,
            results.get().asFile.absolutePath,
            checks.get().asFile.absolutePath,
            engineChecks.get().asFile.absolutePath,
            collectingOften.get().asFile.absolutePath
        ))
    }

suiteTask("nativeSuite", "natively", compileNative, nativeBinary,
        compileNativeRuntimeChecks, nativeRuntimeChecks, nativeEngineChecks, nativeCollectingOften, "run-suite.sh")
val simulatorSuite = suiteTask("simulatorSuite", "in a new iOS simulator", compileSimulator, simulatorBinary,
        compileSimulatorRuntimeChecks, simulatorRuntimeChecks, simulatorEngineChecks, simulatorCollectingOften,
        "run-suite-in-simulator.sh")
simulatorSuite.configure { dependsOn(simulatorAppTests, "simulatorTlsTests") }

val forgetIosStages = tasks.register<Delete>("forgetIosStages") {
    description = "Forget the last run's stage records, so the archive reports only this run's"
    delete(stageRecords)
}

val archiveIosTestResults = tasks.register<Exec>("archiveIosTestResults") {
    group = "verification"
    description = "Copy the simulator stages' results into test-history/<timestamp>-ios with a summary"
    val iosTestsAsked = gradle.startParameter.taskNames.any { it.substringAfterLast(':') == "iosTests" }
    onlyIf("iosTests is running") { iosTestsAsked }
    mustRunAfter(simulatorSuite, simulatorAppTests, "simulatorTlsTests", iosPackagingTests, simulatorReloadTests)
    commandLine("bash", file("archive-ios-results.sh").absolutePath,
            stageRecords.get().asFile.absolutePath,
            layout.projectDirectory.dir("../build/test-results/iosApp").asFile.absolutePath,
            layout.buildDirectory.dir("simulator-suite").get().asFile.absolutePath,
            layout.projectDirectory.dir("../test-history").asFile.absolutePath,
            layout.projectDirectory.dir("../build/test-results/devtoolsIosPackagingTests").asFile.absolutePath,
            layout.projectDirectory.dir("../build/test-results/devtoolsIosSimulatorTests").asFile.absolutePath)
}

simulatorAppTests.configure { mustRunAfter(iosPackagingTests) }

val writersOfWhatASecondGradleBuildsToo = listOf(
        "generateC", "generateCoreC", "compileSimulator", "compileDevice", "compileCoreSimulator", "compileCoreDevice",
        "assembleRuntime", "assembleCoreRuntime")

listOf(packageTheExampleApp, iosPackagingTests, simulatorReloadTests).forEach { startsASecondGradle ->
    startsASecondGradle.configure { mustRunAfter(writersOfWhatASecondGradleBuildsToo) }
}

listOf(simulatorAppTests, tasks.named("simulatorTlsTests"), simulatorSuite, iosPackagingTests,
        simulatorReloadTests).forEach { stage ->
    stage.configure {
        mustRunAfter(forgetIosStages)
        finalizedBy(archiveIosTestResults)
    }
}

tasks.register("iosTests") {
    group = "verification"
    description = "packageIos over a test app, then in fresh simulators: the hosted and UI tests with the packaged " +
        "example app, runApp --ios, the TLS checks, Rebol's suite and the engine checks, then the archive"
    dependsOn(forgetIosStages, iosPackagingTests, simulatorReloadTests, simulatorSuite)
}
