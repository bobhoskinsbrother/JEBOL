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

val compileNative = tasks.register<Exec>("compileNative") {
    group = "build"
    description = "Compile TeaVM's C one file at a time into a native program for this machine"
    dependsOn("generateC")
    inputs.dir(generatedC)
    inputs.dir("src/main/c")
    inputs.file("compile-c.sh")
    outputs.file(nativeBinary)
    commandLine(
        "bash", file("compile-c.sh").absolutePath,
        generatedC.get().asFile.absolutePath,
        file("src/main/c").absolutePath,
        nativeBinary.get().asFile.absolutePath,
        compileJobs.get()
    )
}

val rebolTests = layout.projectDirectory.dir("../rebol3-source/src/tests")

tasks.register<Exec>("nativeSuite") {
    group = "verification"
    description = "Run Rebol's suite through its own harness natively and on the JVM, and require the same output"
    dependsOn(compileNative, "jvmClasses")
    val jvmClasspath = sourceSets["jvm"].runtimeClasspath
    inputs.files(jvmClasspath)
    inputs.file(nativeBinary)
    inputs.file("differs-natively.txt")
    inputs.file("run-suite.sh")
    val results = layout.buildDirectory.dir("native-suite")
    outputs.dir(results)
    val javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
    doFirst {
        environment("JEBOL_JAVA", javaLauncher.get().executablePath.asFile.absolutePath)
        environment("JEBOL_JVM_CLASSPATH", jvmClasspath.asPath)
    }
    commandLine(
        "bash", file("run-suite.sh").absolutePath,
        nativeBinary.get().asFile.absolutePath,
        rebolTests.asFile.absolutePath,
        file("differs-natively.txt").absolutePath,
        results.get().asFile.absolutePath
    )
}
