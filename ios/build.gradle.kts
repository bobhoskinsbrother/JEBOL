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

dependencies {
    implementation("org.jebol:jebol:3.22.5")
    compileOnly("org.teavm:teavm-classlib:0.17.1")
    compileOnly("org.teavm:teavm-core:0.17.1")
    compileOnly("org.teavm:teavm-extension-spi:0.17.1")
    compileOnly("org.teavm:teavm-interop:0.17.1")
    compileOnly("org.jetbrains:annotations:24.1.0")
    "jvmImplementation"("org.jebol:jebol:3.22.5")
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

val coreResources = layout.projectDirectory.dir("../src/main/resources")

val writeResourceList = tasks.register("writeResourceList") {
    group = "build"
    description = "List the library files the native build must carry"
    val library = fileTree(coreResources.dir("org/jebol"))
    inputs.files(library).withPropertyName("libraryFiles")
    val list = layout.buildDirectory.file("generated/resource-list/jebol-resources.txt")
    val resourcesRoot = coreResources.asFile
    outputs.file(list)
    doLast {
        list.get().asFile.parentFile.mkdirs()
        list.get().asFile.writeText(library.files
            .map { it.relativeTo(resourcesRoot).invariantSeparatorsPath }
            .sorted()
            .joinToString("\n"))
    }
}

tasks.named("processResources") {
    dependsOn(writeResourceList)
}

val generatedC = layout.buildDirectory.dir("generated/teavm/c")
val nativeBinary = layout.buildDirectory.file("native/jebol")
val compileJobs = providers.gradleProperty("compileJobs").orElse("8")

val simulatorBinary = layout.buildDirectory.file("simulator/jebol")

fun compileTask(name: String, what: String, binary: Provider<RegularFile>, target: String) =
    tasks.register<Exec>(name) {
        group = "build"
        description = "Compile TeaVM's C one file at a time into $what"
        dependsOn("generateC")
        inputs.dir(generatedC)
        inputs.dir("src/main/c")
        inputs.file("compile-c.sh")
        outputs.file(binary)
        outputs.file(binary.map { file(it.asFile.absolutePath + ".a") })
        commandLine(
            "bash", file("compile-c.sh").absolutePath,
            generatedC.get().asFile.absolutePath,
            file("src/main/c").absolutePath,
            binary.get().asFile.absolutePath,
            compileJobs.get(),
            target
        )
    }

val compileNative = compileTask("compileNative", "a native program for this machine", nativeBinary, "this-machine")
val compileSimulator = compileTask("compileSimulator", "a program for the iOS simulator", simulatorBinary, "simulator")

val nativeRuntimeChecks = layout.buildDirectory.file("native/gc-bounds")
val simulatorRuntimeChecks = layout.buildDirectory.file("simulator/gc-bounds")
val nativeEngineChecks = layout.buildDirectory.file("native/engine-checks")
val simulatorEngineChecks = layout.buildDirectory.file("simulator/engine-checks")

fun compileRuntimeChecksTask(name: String, binary: Provider<RegularFile>, engineChecks: Provider<RegularFile>,
                             compiled: TaskProvider<Exec>, program: Provider<RegularFile>, target: String) =
    tasks.register<Exec>(name) {
        group = "verification"
        description = "Compile checks of the generated native runtime"
        dependsOn(compiled)
        inputs.dir(generatedC)
        inputs.dir("src/runtimeTest/c")
        inputs.files("src/main/c/jebol_mailbox.c", "src/main/c/jebol_mailbox.h")
        inputs.file("compile-runtime-checks.sh")
        inputs.file(program.map { file(it.asFile.absolutePath + ".a") })
        outputs.file(binary)
        outputs.file(engineChecks)
        commandLine("bash", file("compile-runtime-checks.sh").absolutePath,
                generatedC.get().asFile.absolutePath, binary.get().asFile.absolutePath, target,
                program.get().asFile.absolutePath + ".a")
    }

val compileNativeRuntimeChecks = compileRuntimeChecksTask("compileNativeRuntimeChecks", nativeRuntimeChecks,
        nativeEngineChecks, compileNative, nativeBinary, "this-machine")
val compileSimulatorRuntimeChecks = compileRuntimeChecksTask("compileSimulatorRuntimeChecks", simulatorRuntimeChecks,
        simulatorEngineChecks, compileSimulator, simulatorBinary, "simulator")

tasks.register<Exec>("nativeRuntimeTests") {
    group = "verification"
    description = "Run the native runtime checks without Rebol's suite"
    dependsOn(compileNativeRuntimeChecks)
    commandLine("bash", file("run-runtime-checks.sh").absolutePath,
            nativeRuntimeChecks.get().asFile.absolutePath, nativeEngineChecks.get().asFile.absolutePath)
}

tasks.register<Exec>("simulatorRuntimeTests") {
    group = "verification"
    description = "Run the native runtime checks in a temporary iOS simulator without Rebol's suite"
    dependsOn(compileSimulatorRuntimeChecks)
    commandLine("bash", file("run-suite-in-simulator.sh").absolutePath,
            "--runtime-checks", simulatorRuntimeChecks.get().asFile.absolutePath,
            simulatorEngineChecks.get().asFile.absolutePath)
}

val rebolTests = layout.projectDirectory.dir("../rebol3-source/src/tests")

fun suiteTask(name: String, where: String, compile: TaskProvider<Exec>, binary: Provider<RegularFile>,
               compileChecks: TaskProvider<Exec>, checks: Provider<RegularFile>,
               engineChecks: Provider<RegularFile>, runner: String) =
    tasks.register<Exec>(name) {
        group = "verification"
        description = "Run Rebol's suite through its own harness $where and on the JVM, and require the same output"
        dependsOn(compile, compileChecks, "jvmClasses")
        val jvmClasspath = sourceSets["jvm"].runtimeClasspath
        inputs.files(jvmClasspath)
        inputs.file(binary)
        inputs.file(checks)
        inputs.file(engineChecks)
        inputs.file("differs-natively.txt")
        inputs.files("run-suite.sh", "run-runtime-checks.sh", runner)
        inputs.dir(rebolTests)
        inputs.dir("../src/testFixtures/resources/rebol-suite")
        val results = layout.buildDirectory.dir(name.replace(Regex("([A-Z])"), "-$1").lowercase())
        outputs.dir(results)
        val javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
        doFirst {
            environment("JEBOL_JAVA", javaLauncher.get().executablePath.asFile.absolutePath)
            environment("JEBOL_JVM_CLASSPATH", jvmClasspath.asPath)
        }
        commandLine(
            "bash", file(runner).absolutePath,
            binary.get().asFile.absolutePath,
            rebolTests.asFile.absolutePath,
            file("differs-natively.txt").absolutePath,
            results.get().asFile.absolutePath,
            checks.get().asFile.absolutePath,
            engineChecks.get().asFile.absolutePath
        )
    }

suiteTask("nativeSuite", "natively", compileNative, nativeBinary,
        compileNativeRuntimeChecks, nativeRuntimeChecks, nativeEngineChecks, "run-suite.sh")
suiteTask("simulatorSuite", "in a new iOS simulator", compileSimulator, simulatorBinary,
        compileSimulatorRuntimeChecks, simulatorRuntimeChecks, simulatorEngineChecks, "run-suite-in-simulator.sh")
