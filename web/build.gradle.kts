import javax.inject.Inject

plugins {
    id("jebol-java")
    id("jebol-suites")
    id("org.teavm") version "0.16.0"
}

val core = rootProject

dependencies {
    implementation(core)
    "teavmImplementation"(core)
    "teavmImplementation"(project(":debugger"))
    EXTENSIONS_THE_SITE_CARRIES.forEach { "teavmImplementation"(project(":extensions:$it")) }
    OPTIONAL_PARTS.forEach { "teavmImplementation"(project(":optional:$it")) }
    OPTIONAL_PARTS.forEach { "functionalTestRuntimeOnly"(project(":optional:$it")) }
    "teavmCompileOnly"("org.teavm:teavm-classlib:0.16.0")
    "teavmCompileOnly"("org.teavm:teavm-core:0.16.0")
    "teavmCompileOnly"("org.teavm:teavm-extension-spi:0.16.0")
    "teavmCompileOnly"("org.teavm:teavm-interop:0.16.0")
    "teavmCompileOnly"("org.jetbrains:annotations:24.1.0")
}

tasks.jar {
    archiveBaseName = "jebol-web"
}

sourceSets.named("teavm") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

teavm {
    wasmGC {
        mainClass.set("dev.jebol.adapter.web.WorkerInterpreter")
        targetFileName.set("jebol-web")
        obfuscated.set(false)
        outOfProcess.set(false)
    }
}

val webBuild = core.layout.buildDirectory.dir("generated/teavm/wasm-gc")
val coreResources = core.layout.projectDirectory.dir("src/main/resources")

tasks.named<org.teavm.gradle.tasks.GenerateWasmGCTask>("generateWasmGC") {
    outputDir.set(webBuild.map { it.asFile })
}

tasks.named<org.teavm.gradle.tasks.CopyWasmGCRuntimeTask>("copyWasmGCRuntime") {
    outputFile.set(webBuild.map { it.file("jebol-web-runtime.js") })
}

val copyWorkerScript = tasks.register<Copy>("copyWorkerScript") {
    group = "build"
    description = "Put the worker's shell script beside the WebAssembly module"
    from("src/teavm/js/jebol-worker.js", "src/teavm/js/jebol-worker-host.js")
    into(webBuild)
}

val copyPageScripts = tasks.register<Copy>("copyPageScripts") {
    group = "build"
    description = "Put the page's scripts for the interpreter's asks and the history beside the WebAssembly module"
    from("src/main/resources/jebol-page/jebol-asks.js", "src/main/resources/jebol-page/jebol-navigation.js",
        "src/main/resources/jebol-page/jebol-paint.js", "src/main/resources/jebol-page/jebol-screen.js",
        "src/main/resources/jebol-page/jebol-input.js", "site/jebol-loading.js", "site/jebol-runner.js",
        "site/jebol-service-worker.js")
    into(webBuild)
}

val FIXED_WIDTH_FONT = "dev/jebol/fonts/NotoSansMono-Regular.ttf"

val copyCarriedFont = tasks.register<Copy>("copyCarriedFont") {
    group = "build"
    description = "Put the fonts this build carries beside the WebAssembly module"
    from(coreResources.file("dev/jebol/fonts/NotoSans-Regular.ttf"), coreResources.file(FIXED_WIDTH_FONT))
    into(webBuild)
}

tasks.named("buildWasmGC") {
    dependsOn(copyWorkerScript, copyPageScripts, copyCarriedFont)
}

val extensionProjects = listOf("sqlite")

val siteExtensionJars: FileCollection = files(providers.gradleProperty("extensions")
    .map { named -> named.split(",").map(String::trim).filter(String::isNotEmpty).map { core.file(it) } }
    .getOrElse(emptyList()))

abstract class CheckSiteExtensions : DefaultTask() {

    @get:Inject
    abstract val archives: ArchiveOperations

    @get:InputFiles
    abstract val jars: ConfigurableFileCollection

    @TaskAction
    fun check() {
        jars.files.forEach { jar ->
            val descriptor = archives.zipTree(jar).matching { include("META-INF/jebol/extension.reb") }.files
            val text = descriptor.firstOrNull()?.readText() ?: ""
            whyNoSiteCanCarry(jar.path, text)?.let { throw GradleException(it) }
        }
    }
}

val checkSiteExtensions = tasks.register<CheckSiteExtensions>("checkSiteExtensions") {
    group = "verification"
    description = "Refuse an extension named with -Pextensions that has no web setup"
    jars.from(siteExtensionJars)
}

val unpackSiteExtensions = tasks.register<Sync>("unpackSiteExtensions") {
    group = "build"
    description = "Unpack each jar named with -Pextensions, so the WasmGC build never reads a jar rebuilt under it"
    dependsOn(checkSiteExtensions)
    siteExtensionJars.forEach { jar ->
        from(zipTree(jar)) {
            into(jar.nameWithoutExtension)
        }
    }
    into(layout.buildDirectory.dir("generated/site-extensions"))
}

tasks.named<org.teavm.gradle.tasks.GenerateWasmGCTask>("generateWasmGC") {
    siteExtensionJars.forEach { jar ->
        classpath.from(unpackSiteExtensions.map { it.destinationDir.resolve(jar.nameWithoutExtension) })
    }
    dependsOn(unpackSiteExtensions)
}

fun org.teavm.gradle.tasks.GenerateWasmGCTask.buildsAgainInto(folder: String) {
    group = "build"
    val plain = tasks.named<org.teavm.gradle.tasks.GenerateWasmGCTask>("generateWasmGC")
    mainClass.set(plain.flatMap { it.mainClass })
    targetFileName.set(plain.flatMap { it.targetFileName })
    obfuscated.set(plain.flatMap { it.obfuscated })
    strict.set(plain.flatMap { it.strict })
    debugInformation.set(plain.flatMap { it.debugInformation })
    optimization.set(plain.flatMap { it.optimization })
    fastGlobalAnalysis.set(plain.flatMap { it.fastGlobalAnalysis })
    outOfProcess.set(plain.flatMap { it.outOfProcess })
    processMemory.set(plain.flatMap { it.processMemory })
    daemonClasspath.from(plain.map { it.daemonClasspath })
    outputDir.set(core.layout.buildDirectory.dir("generated/teavm/$folder").map { it.asFile })
    mustRunAfter(plain)
}

fun classpathWithExtensions(): FileCollection =
    files(tasks.named<org.teavm.gradle.tasks.GenerateWasmGCTask>("generateWasmGC").map { it.classpath },
        extensionProjects.map { project(":extensions:$it").extensions.getByType<SourceSetContainer>()["main"].output })

val buildWasmGCWithExtensions = tasks.register<org.teavm.gradle.tasks.GenerateWasmGCTask>("buildWasmGCWithExtensions") {
    description = "The WasmGC build again, carrying every extension in extensions/, for their end-to-end tests"
    classpath.from(classpathWithExtensions())
    buildsAgainInto("wasm-gc-extensions")
}

val buildCoreWasmGC = tasks.register<org.teavm.gradle.tasks.GenerateWasmGCTask>("buildCoreWasmGC") {
    description = "The WasmGC build with every extension and no optional part, for an app that runs on the core"
    dependsOn("writeCoreWebResourceList")
    val optionalParts = core.file("optional").toPath()
    classpath.from(layout.buildDirectory.dir("generated/web-core"))
    classpath.from(classpathWithExtensions().filter { !it.toPath().startsWith(optionalParts) })
    PARTS_WHOSE_CODE_EXTENSIONS_CALL.forEach { part ->
        classpath.from(project(":optional:$part").extensions.getByType<SourceSetContainer>()["main"].output.classesDirs)
    }
    buildsAgainInto("wasm-gc-core")
    mustRunAfter(buildWasmGCWithExtensions)
}

tasks.register<Sync>("assembleWebBuildWithExtensions") {
    group = "build"
    description = "The web build's files with the WasmGC build that carries every extension, and their assets"
    dependsOn(tasks.named("buildWasmGC"))
    from(webBuild) {
        exclude("jebol-web.wasm")
    }
    from(buildWasmGCWithExtensions) {
        include("jebol-web.wasm")
    }
    extensionProjects.forEach { extension ->
        from(project(":extensions:$extension").tasks.named("jar").map { zipTree((it as Jar).archiveFile) }) {
            include("META-INF/jebol/assets/**")
            eachFile { path = this.name }
            includeEmptyDirs = false
        }
    }
    into(core.layout.buildDirectory.dir("generated/web-with-extensions"))
}

val assembleCoreWebBuild = tasks.register<Sync>("assembleCoreWebBuild") {
    group = "build"
    description = "The web build's files with the WasmGC build that has no optional part"
    dependsOn(tasks.named("buildWasmGC"))
    from(webBuild) {
        exclude("jebol-web.wasm")
    }
    from(buildCoreWasmGC) {
        include("jebol-web.wasm")
    }
    into(core.layout.buildDirectory.dir("generated/web-core"))
}

tasks.register<Sync>("assembleSite") {
    group = "build"
    description = "Assemble the static site: a runner page and the app it runs"
    dependsOn(tasks.named("buildWasmGC"))
    val theApp = core.file(providers.gradleProperty("siteDir").getOrElse("examples/r3-gui"))
    val theRunner = layout.projectDirectory.file("site/runner.html")
    inputs.property("appDirectory", theApp.path)
    inputs.file(theRunner).withPropertyName("runnerPage")
    val siteDirectory = core.layout.buildDirectory.dir("site")
    into(siteDirectory)
    from(theApp)
    from(webBuild) {
        include("jebol-web.wasm", "jebol-web-runtime.js", "jebol-worker.js", "jebol-worker-host.js", "jebol-asks.js",
            "jebol-navigation.js", "jebol-paint.js", "jebol-screen.js", "jebol-input.js", "jebol-loading.js",
            "jebol-runner.js", "jebol-service-worker.js",
            "NotoSans-Regular.ttf", "NotoSansMono-Regular.ttf")
    }
    from(coreResources.file("dev/jebol/fonts/NotoSans-OFL.txt"))
    putLicencesBeside(project)
    from(unpackSiteExtensions) {
        include("*/META-INF/jebol/assets/**")
        eachFile { path = this.name }
        includeEmptyDirs = false
    }
    doLast {
        val site = siteDirectory.get().asFile
        val names = theApp.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(theApp).invariantSeparatorsPath }
            .sorted()
            .toList()
        val filesJson = names.joinToString(",", "[", "]") { name ->
            "\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        }
        site.resolve("app.json").writeText("{\"files\":$filesJson,\"entry\":\"main.reb\"}")
        if (!site.resolve("index.html").exists()) {
            theRunner.asFile.copyTo(site.resolve("index.html"))
        }
    }
}

fun registerResourceList(name: String, folder: String, parts: List<String>) = tasks.register(name) {
    group = "build"
    description = "List the library files a web build must carry"
    val resourceRoots = listOf(coreResources.asFile) + parts.map { core.file("optional/$it/src/main/resources") }
    val libraryByRoot = resourceRoots.associateWith { core.fileTree(it.resolve("dev/jebol")) }
    val fetchedByThePage = FIXED_WIDTH_FONT
    inputs.files(libraryByRoot.values).withPropertyName("libraryFiles")
    val list = layout.buildDirectory.file("generated/$folder/jebol-resources.txt")
    outputs.file(list)
    doLast {
        list.get().asFile.parentFile.mkdirs()
        list.get().asFile.writeText(libraryByRoot
            .flatMap { (root, library) -> library.files.map { it.relativeTo(root).invariantSeparatorsPath } }
            .minus(fetchedByThePage)
            .sorted()
            .joinToString("\n"))
    }
}

val writeTheWebResourceList = registerResourceList("writeTheWebResourceList", "web", OPTIONAL_PARTS)
registerResourceList("writeCoreWebResourceList", "web-core", emptyList())

sourceSets["teavm"].resources.srcDir(layout.buildDirectory.dir("generated/web"))

tasks.named("processTeavmResources") {
    dependsOn(writeTheWebResourceList)
}

dependencies {
    listOf("unitTest", "functionalTest", "endToEndTest", "networkTest").forEach { suite ->
        add("${suite}RuntimeOnly", testFixtures(project(":desktop")))
    }
}

tasks.named<Test>("endToEndTests") {
    dependsOn("buildWasmGC", "assembleSite", assembleCoreWebBuild)
    systemProperty("jebol.coreWebBuild", core.layout.buildDirectory.dir("generated/web-core").get().asFile.path)
    if (browsersCollideOn(providers.systemProperty("os.name").get())) {
        maxParallelForks = 1
    }
}

tasks.withType<Test>().configureEach {
    systemProperties.remove("teavm.junit.target")?.let { target ->
        jvmArgumentProviders.add(PlacesOnThisMachine(provider { listOf("-Dteavm.junit.target=$target") }))
    }
}
