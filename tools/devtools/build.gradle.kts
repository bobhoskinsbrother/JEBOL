
plugins {
    id("tools-java")
    id("tools-suites")
    `java-gradle-plugin`
    `maven-publish`
}

val tools = rootProject
val exampleApp = tools.file("../examples/an-app-of-ones-own").canonicalPath

fun carried(name: String, notation: String) =
    configurations.create(name) { isTransitive = false }.also { dependencies.add(it.name, notation) }

val interpreterJar = carried("interpreterJar", jebol("jebol-interpreter"))
val debuggerJar = carried("debuggerJar", jebol("jebol-debugger"))
val coreJar = carried("coreJar", jebol("jebol-core"))
val fullJar = carried("fullJar", jebol("jebol-full"))
val webBuild = carried("webBuild", jebolArchive("jebol-web-build"))
val jebolExtensions = carried("extensionsBuild", jebolArchive("jebol-extensions"))
val jebolDistribution = carried("jebolDistribution", jebolArchive("jebol-distribution"))
val androidRuntime = carried("androidRuntime", jebolArchive("jebol-android"))
val iosRuntime = carried("iosRuntime", jebolArchive("jebol-ios"))
val published = file(tools.file(providers.gradleProperty("jebolRepository").getOrElse("../build/jebol-repo")))
val hasAndroidRuntime = published.resolve("dev/jebol/jebol-android").isDirectory
val hasIosRuntime = published.resolve("dev/jebol/jebol-ios").isDirectory

configurations.runtimeClasspath { extendsFrom(interpreterJar) }

dependencies {
    compileOnly(jebol("jebol-interpreter"))
    compileOnly(jebol("jebol-debugger"))
    "testFixturesImplementation"(gradleTestKit())
    "testFixturesImplementation"(jebol("jebol-interpreter"))
    "testFixturesImplementation"(jebol("jebol-debugger"))
}

val androidPackagingTest = sourceSets.create("androidPackagingTest")
val iosPackagingTest = sourceSets.create("iosPackagingTest")
listOf(androidPackagingTest, iosPackagingTest).forEach { suite ->
    suite.compileClasspath += sourceSets.main.get().output
    suite.runtimeClasspath += sourceSets.main.get().output
    configurations.named(suite.implementationConfigurationName) {
        extendsFrom(configurations["functionalTestImplementation"])
    }
    configurations.named(suite.runtimeOnlyConfigurationName) {
        extendsFrom(configurations["functionalTestRuntimeOnly"])
    }
    resolvesForDesktopJava(suite)
}
compilesForDesktopJava(sourceSets["endToEndTest"])
givesRequiredJavaTo(sourceSets.main.get(), "dev.jebol.devtools")

dependencies {
    SUITE_SOURCE_SETS.forEach { suite ->
        add("${suite}Implementation", jebol("jebol-debugger"))
        add("${suite}Implementation", jebol("jebol-debugger-test-fixtures"))
    }
    "unitTestImplementation"(jebol("jebol-interpreter"))
    "endToEndTestImplementation"(jebol("jebol-web-test-fixtures"))
    "endToEndTestImplementation"(jebol("jebol-desktop-test-fixtures"))
    "endToEndTestImplementation"(jebol("jebol-full"))
}

gradlePlugin {
    plugins {
        create("jebolDevtools") {
            id = "dev.jebol.devtools"
            implementationClass = "dev.jebol.devtools.gradle.JebolDevtoolsPlugin"
        }
    }
    testSourceSets(sourceSets["functionalTest"], sourceSets["endToEndTest"], androidPackagingTest, iosPackagingTest)
}

val sqliteWebAssets = listOf("jebol-sqlite.js", "sqlite3.js", "sqlite3.wasm")
val theProgram = "jebol-web.wasm"
val carriedRoot = layout.buildDirectory.dir("generated/devtools-carried")

val unpackPublished = tasks.register<Sync>("unpackPublished") {
    description = "What JEBOL publishes as archives, as files"
    into(layout.buildDirectory.dir("published"))
    from(contentsOf(webBuild)) { into("web") }
    from(contentsOf(jebolExtensions)) { into("extensions") }
    from(contentsOf(jebolDistribution)) {
        include("*/docs/**/*.html", "*/docs/assets/guide-menu.js")
        eachFile { path = path.replaceFirst(Regex("^.*?/docs/"), "manual/") }
        includeEmptyDirs = false
        into("manual")
    }
    if (hasAndroidRuntime) {
        from(contentsOf(androidRuntime)) { into("android") }
    }
    if (hasIosRuntime) {
        from(contentsOf(iosRuntime)) { into("ios") }
    }
}

val assembleDevtoolsRuntime = tasks.register<Sync>("assembleDevtoolsRuntime") {
    group = "build"
    description = "Gather what jebol-devtools carries: JEBOL's jars, its runtime on each system, the extensions and the templates"
    dependsOn(unpackPublished)
    val unpacked = layout.buildDirectory.dir("published").get()
    into(carriedRoot.map { it.dir("dev/jebol/devtools") })
    from(coreJar) {
        into("runtime/desktop")
        rename { "jebol-core.jar" }
    }
    from(fullJar) {
        into("runtime/desktop")
        rename { "jebol-full.jar" }
    }
    from(project(":dev").tasks.named("devJar")) {
        into("runtime/desktop")
        rename { "jebol-dev.jar" }
    }
    from(unpacked.dir("extensions")) {
        into("runtime/extensions")
        exclude("known-extensions.txt")
        eachFile { path = path.replace(Regex("(runtime/extensions/[^/]+)/"), "$1/jvm/") }
        includeEmptyDirs = false
    }
    from(unpacked.file("extensions/known-extensions.txt"))
    from(unpacked.dir("web/full")) {
        into("runtime/web")
        exclude(sqliteWebAssets)
        exclude(theProgram)
    }
    from(unpacked.dir("web/full")) {
        into("runtime/web-full")
        include(theProgram)
    }
    from(unpacked.dir("web/core")) {
        into("runtime/web-core")
        include(theProgram)
    }
    from(unpacked.dir("web/full")) {
        into("runtime/extensions/sqlite/web")
        include(sqliteWebAssets)
    }
    from(unpacked.dir("web")) {
        include("NotoSans-OFL.txt", "JEBOL-LICENSE.txt", "JEBOL-NOTICE.txt")
        into("runtime/licences")
    }
    from(unpacked.file("web/runner.html")) {
        into("templates/web")
        rename { "index.html" }
        val pageHead = """
            <title>${'$'}{jebol.title}</title>
            <link rel="manifest" href="manifest.webmanifest">
            <meta name="theme-color" content="${'$'}{jebol.colour}">
            """.trimIndent()
        filter { line -> if (line.trim() == "<title>JEBOL</title>") pageHead else line }
    }
    from(layout.projectDirectory.dir("src/templates")) {
        into("templates")
    }
    from(tools.file("gradle/wrapper")) {
        into("runtime/gradle/wrapper")
    }
    from(unpacked.dir("android/debugging")) { into("runtime/android-debug") }
    from(unpacked.dir("android/runtime")) { into("runtime/android") }
    from(unpacked.dir("android/optional")) { into("runtime/android-optional") }
    from(unpacked.dir("android/sqlite")) {
        into("runtime/extensions/sqlite/android")
        rename("jebol-android-sqlite.aar", "jebol-sqlite-android.aar")
    }
    from(unpacked.dir("ios/full")) { into("runtime/ios") }
    from(unpacked.dir("ios/core")) { into("runtime/ios-core") }
    from(unpacked.dir("manual")) { into("manual") }
    from(tools.file("devtools-app/app")) {
        exclude("build/**", "linux/**", "macos/**", "windows/**", ".gitignore")
        into("workbench")
    }
    doLast {
        val root = destinationDir
        val listed = root.walkTopDown().filter { it.isFile && it.name != "carried.txt" }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .sorted()
            .toList()
        root.resolve("carried.txt").writeText(listed.joinToString("\n", postfix = "\n"))
    }
}

sourceSets.main {
    resources.srcDir(assembleDevtoolsRuntime.map { carriedRoot.get() })
}

tasks.processResources {
    from(tools.file("devtools-app/app")) {
        include("app-user.reb", "match.txt")
        into("dev/jebol/devtools/llm")
    }
}

tasks.jar {
    archiveBaseName = "jebol-devtools"
}

(components["java"] as AdhocComponentWithVariants).apply {
    withVariantsFromConfiguration(configurations["testFixturesApiElements"]) { skip() }
    withVariantsFromConfiguration(configurations["testFixturesRuntimeElements"]) { skip() }
}

val devtoolsRepository = tools.layout.buildDirectory.dir("devtools-repo")

tasks.named<Jar>("jar") {
    from(contentsOf(interpreterJar)) {
        exclude("META-INF/MANIFEST.MF")
    }
}

publishing {
    repositories {
        maven {
            name = "devtools"
            url = uri(devtoolsRepository)
        }
    }
}

afterEvaluate {
    publishing.publications.withType<MavenPublication>().named("pluginMaven") {
        artifactId = "jebol-devtools"
    }
}

val emptyDevtoolsRepository = tasks.register<Delete>("emptyDevtoolsRepository") {
    description = "Take out of build/devtools-repo what an earlier build published"
    delete(devtoolsRepository)
}

tasks.withType<PublishToMavenRepository>().configureEach {
    dependsOn(emptyDevtoolsRepository)
}

val publishDevtools = tasks.register("publishDevtools") {
    group = "publishing"
    description = "Publish the plugin into build/devtools-repo"
    dependsOn("publishAllPublicationsToDevtoolsRepository")
}

val launcher = sourceSets.create("launcher")

dependencies {
    "launcherCompileOnly"(jebol("jebol-full"))
}

tasks.named<JavaCompile>(launcher.compileJavaTaskName) {
    options.release.set(8)
    options.compilerArgs.add("-Xlint:-options")
}

val classesOfTheLauncher =
    listOf("JebolLauncher", "JavaVersionCheck").map { "dev/jebol/adapter/cli/$it.class" }

val devtoolsJar = tasks.register<Jar>("devtoolsJar") {
    group = "build"
    description = "The dev tools as a program: one jar that writes, runs and packages an app, and needs no other file"
    archiveBaseName = "jebol-devtools"
    destinationDirectory = tools.layout.buildDirectory.dir("libs")
    from(launcher.output)
    from(contentsOf(fullJar)) {
        include(classesOfTheLauncher)
    }
    inputs.property("classesOfTheLauncher", classesOfTheLauncher)
    from(sourceSets.main.get().output) {
        exclude("dev/jebol/devtools/gradle/**")
    }
    from(contentsOf(interpreterJar)) {
        exclude("META-INF/MANIFEST.MF")
    }
    from(contentsOf(debuggerJar)) {
        exclude("META-INF/MANIFEST.MF", "META-INF/LICENSE", "META-INF/NOTICE")
    }
    manifest {
        attributes(
            "Main-Class" to "dev.jebol.devtools.DevtoolsLauncher",
            "Implementation-Version" to JEBOL_RELEASE,
            "Specification-Version" to JEBOL_VERSION,
        )
    }
}

tasks.register<Sync>("releaseDevtoolsJar") {
    group = "publishing"
    description = "The dev tools' jar as it is given out, with every platform's runtime in it, and its checksum"
    from(devtoolsJar) {
        rename { "jebol-devtools.jar" }
    }
    into(tools.layout.buildDirectory.dir("release"))
    preserve {
        include("jebol-devtools-*", "jebol-$JEBOL_RELEASE*", "brew/**", "winget/**")
    }
    val missing = buildList {
        if (!hasAndroidRuntime) add("Android's, which needs the Android SDK")
        if (!hasIosRuntime) add("iOS's, which needs a Mac with Xcode and its iOS platform")
    }
    doFirst {
        if (missing.isNotEmpty()) {
            throw GradleException("a jar to give out carries every platform's runtime, and this one lacks ${missing.joinToString(" and ")}")
        }
    }
    doLast {
        writeChecksumBeside(destinationDir.resolve("jebol-devtools.jar"))
    }
}

val jebolCommand = tasks.register<Sync>("assembleJebolCommand") {
    group = "build"
    description = "What the command jebol runs on: JEBOL, the dev tools and the extensions that need nothing else"
    from(fullJar) {
        rename { "jebol.jar" }
    }
    val releasedJar = providers.gradleProperty("releasedJar")
    from(if (releasedJar.isPresent) file(releasedJar.get()) else devtoolsJar) {
        rename { "jebol-devtools.jar" }
    }
    from(contentsOf(jebolDistribution)) {
        include("*/extensions/**", "*/LICENSE", "*/NOTICE")
        eachFile { path = path.replaceFirst(Regex("^[^/]+/(extensions/)?"), "") }
        includeEmptyDirs = false
    }
    into(tools.layout.buildDirectory.dir("jebol-command"))
}

val release = sourceSets.create("release")
release.compileClasspath += sourceSets.main.get().output
release.runtimeClasspath += sourceSets.main.get().output
configurations.named(release.implementationConfigurationName) {
    extendsFrom(configurations["implementation"])
}
dependencies {
    "releaseImplementation"(jebol("jebol-interpreter"))
}
sourceSets["endToEndTest"].compileClasspath += release.output
sourceSets["endToEndTest"].runtimeClasspath += release.output

val jebolDeclaration = tools.file("jebol-command")

fun packagesJebolFor(manager: String) =
    tasks.register<JavaExec>("packageJebolFor${manager.replaceFirstChar(Char::uppercase)}") {
        group = "publishing"
        description = "The command jebol as a package for $manager, and what installs it, in build/jebol-packages"
        dependsOn(jebolCommand)
        javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA) }
        classpath = release.runtimeClasspath
        mainClass = "dev.jebol.devtools.JebolPackages"
        args(manager, jebolDeclaration.path, jebolCommand.get().destinationDir.path, JEBOL_RELEASE,
            tools.layout.buildDirectory.dir("jebol-packages").get().asFile.path)
    }

packagesJebolFor("apt")

fun releasesJebolFor(manager: String, downloads: String, ending: String, instructions: String): TaskProvider<Copy> {
    val packaged = packagesJebolFor(manager)
    return tasks.register<Copy>("releaseJebolFor${manager.replaceFirstChar(Char::uppercase)}") {
        group = "publishing"
        description = "The command jebol for $manager as it is given out, its checksum, and what goes to $manager's own repository"
        dependsOn(packaged)
        val made = tools.layout.buildDirectory.dir("jebol-packages/$manager")
        from(made.map { it.dir(downloads) }) { include(ending) }
        from(made.map { it.dir(instructions) }) { into(manager) }
        includeEmptyDirs = false
        into(tools.layout.buildDirectory.dir("release"))
        doLast {
            made.get().dir(downloads).asFileTree.matching { include(ending) }
                .forEach { writeChecksumBeside(destinationDir.resolve(it.name)) }
        }
    }
}

releasesJebolFor("brew", "downloads", "*.tar.gz", "tap")
releasesJebolFor("winget", "package", "*.msi", "package/manifests")

tasks.withType<Test>().configureEach {
    systemProperty("jebol.gradleClient", tools.file("gradle/wrapper/gradle-wrapper.jar").path)
    systemProperty("jebol.templates", file("src/templates").path)
    systemProperty("jebol.exampleApp", exampleApp)
}

fun Test.runsTheDevtoolsJar() {
    dependsOn(devtoolsJar)
    systemProperty("jebol.devtoolsJar", devtoolsJar.get().archiveFile.get().asFile.path)
}

tasks.named<Test>("endToEndTests") {
    dependsOn(publishDevtools, jebolCommand)
    runsTheDevtoolsJar()
    dependsOn(":gradle-plugin:writePlugin")
    systemProperty("jebol.pluginRepository", devtoolsRepository.get().asFile.path)
    systemProperty("jebol.pluginRelease", tools.layout.buildDirectory.dir("plugin-release").get().asFile.path)
    systemProperty("jebol.release", JEBOL_RELEASE)
    systemProperty("jebol.commandFolder", jebolCommand.get().destinationDir.path)
    systemProperty("jebol.commandDeclaration", jebolDeclaration.path)
    if (installedAppsCollideOn(providers.systemProperty("os.name").get())) {
        maxParallelForks = 1
    }
}

fun packagingSuite(name: String, what: String, suite: SourceSet, choosesTests: Test.() -> Unit) =
    tasks.register<Test>(name) {
        description = what
        runsTheTestsIn(suite)
        choosesTests()
        maxParallelForks = 1
        outputs.upToDateWhen { false }
    }

packagingSuite("androidPackagingTests", "packageAndroid over a test app, with the Android SDK", androidPackagingTest) {
    useJUnitPlatform { excludeTags(TESTS_THAT_RUN_ON_A_PHONE) }
    runsTheDevtoolsJar()
}

packagingSuite("androidPhoneTests", "runApp --android on the phone or emulator named by -Pphone", androidPackagingTest) {
    useJUnitPlatform { includeTags(TESTS_THAT_RUN_ON_A_PHONE) }
    providers.gradleProperty("phone").orNull?.let { systemProperty("jebol.phone", it) }
    dependsOn(publishDevtools)
    runsTheDevtoolsJar()
}

packagingSuite("iosPackagingTests", "packageIos over a test app, with Xcode, on a Mac", iosPackagingTest) {
    useJUnitPlatform { excludeTags(TESTS_THAT_RUN_IN_THE_SIMULATOR) }
    runsTheDevtoolsJar()
}

packagingSuite("iosSimulatorTests", "runApp --ios in the open simulator named by -Psimulator", iosPackagingTest) {
    useJUnitPlatform { includeTags(TESTS_THAT_RUN_IN_THE_SIMULATOR) }
    providers.gradleProperty("simulator").orNull?.let { systemProperty("jebol.simulator", it) }
    dependsOn(publishDevtools)
    runsTheDevtoolsJar()
}

tasks.register<Test>("windowTests") {
    description = "The end-to-end tests that open a packaged app's real window, in one fork that is not headless"
    runsTheTestsIn(sourceSets["endToEndTest"])
    opensRealWindows()
    dependsOn(publishDevtools)
    runsTheDevtoolsJar()
}
