plugins {
    id("jebol-java")
    id("jebol-suites")
    `java-gradle-plugin`
    `maven-publish`
}

val core = rootProject

val debugger = project(":debugger")

dependencies {
    implementation(core)
    compileOnly(debugger)
    "testFixturesImplementation"(gradleTestKit())
    "testFixturesImplementation"(debugger)
    listOf("unitTest", "functionalTest", "endToEndTest").forEach { suite ->
        add("${suite}Implementation", debugger)
        add("${suite}Implementation", testFixtures(debugger))
    }
    "endToEndTestImplementation"(testFixtures(project(":web")))
    "endToEndTestImplementation"(project(":desktop"))
    "endToEndTestImplementation"(testFixtures(project(":desktop")))
}

val androidPackagingTest = sourceSets.create("androidPackagingTest") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations.named("androidPackagingTestImplementation") {
    extendsFrom(configurations["functionalTestImplementation"])
}
dependencies {
    "androidPackagingTestImplementation"(testFixtures(project(":debugger")))
}
configurations.named("androidPackagingTestRuntimeOnly") {
    extendsFrom(configurations["functionalTestRuntimeOnly"])
}
resolvesForDesktopJava(androidPackagingTest)
val iosPackagingTest = sourceSets.create("iosPackagingTest") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations.named("iosPackagingTestImplementation") {
    extendsFrom(configurations["functionalTestImplementation"])
}
dependencies {
    "iosPackagingTestImplementation"(testFixtures(project(":debugger")))
}
configurations.named("iosPackagingTestRuntimeOnly") {
    extendsFrom(configurations["functionalTestRuntimeOnly"])
}
resolvesForDesktopJava(iosPackagingTest)
compilesForDesktopJava(sourceSets["endToEndTest"])

gradlePlugin {
    plugins {
        create("jebolDevtools") {
            id = "org.jebol.devtools"
            implementationClass = "org.jebol.devtools.gradle.JebolDevtoolsPlugin"
        }
    }
    testSourceSets(sourceSets["functionalTest"], sourceSets["endToEndTest"], androidPackagingTest, iosPackagingTest)
}

val sqliteWebAssets = listOf("jebol-sqlite.js", "sqlite3.js", "sqlite3.wasm")
val theProgram = "jebol-web.wasm"
val carriedRoot = layout.buildDirectory.dir("generated/devtools-carried")

val assembleDevtoolsRuntime = tasks.register<Sync>("assembleDevtoolsRuntime") {
    group = "build"
    description = "Gather what jebol-devtools carries: the shipped jar, the web runtime, SQLite, Postgres and the page's template"
    into(carriedRoot.map { it.dir("org/jebol/devtools") })
    listOf("core", "full").forEach { product ->
        from(project(":desktop").tasks.named("${product}Jar")) {
            into("runtime/desktop")
            rename { "jebol-$product.jar" }
        }
    }
    from(project(":dev").tasks.named("devJar")) {
        into("runtime/desktop")
        rename { "jebol-dev.jar" }
    }
    EXTENSIONS.forEach { extension ->
        from(project(":extensions:$extension").tasks.named("assembleExtension")) {
            into("runtime/extensions/$extension/jvm")
        }
    }
    from(project(":web").tasks.named("assembleWebBuildWithExtensions")) {
        into("runtime/web")
        exclude(sqliteWebAssets)
        exclude(theProgram)
    }
    from(project(":web").tasks.named("assembleWebBuildWithExtensions")) {
        into("runtime/web-full")
        include(theProgram)
    }
    from(project(":web").tasks.named("buildCoreWasmGC")) {
        into("runtime/web-core")
        include(theProgram)
    }
    from(project(":web").tasks.named("assembleWebBuildWithExtensions")) {
        into("runtime/extensions/sqlite/web")
        include(sqliteWebAssets)
    }
    from(core.file("src/main/resources/org/jebol/fonts/NotoSans-OFL.txt")) {
        into("runtime/web")
    }
    from(project(":web").file("site/runner.html")) {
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
    from(core.file("gradle/wrapper")) {
        into("runtime/gradle/wrapper")
    }
    gradle.includedBuilds.firstOrNull { it.name == "android" }?.let { android ->
        dependsOn(android.task(":runtime:assembleRelease"), android.task(":host:assembleRelease"),
            android.task(":debugging:assembleRelease"), android.task(":sqlite:assembleRelease"))
        from(android.projectDir.resolve("debugging/build/outputs/aar/debugging-release.aar")) {
            into("runtime/android-debug")
            rename { "jebol-android-debugging.aar" }
        }
        from(project(":debugger").tasks.named("jar")) {
            into("runtime/android-debug")
        }
        from(android.projectDir.resolve("sqlite/build/outputs/aar/sqlite-release.aar")) {
            into("runtime/extensions/sqlite/android")
            rename { "jebol-sqlite-android.aar" }
        }
        from(project(":extensions:sqlite").tasks.named("jar")) {
            into("runtime/extensions/sqlite/android")
        }
        from(android.projectDir.resolve("runtime/build/outputs/aar/runtime-release.aar")) {
            into("runtime/android")
            rename { "jebol-android-runtime.aar" }
        }
        from(android.projectDir.resolve("host/build/outputs/aar/host-release.aar")) {
            into("runtime/android")
            rename { "jebol-android-host.aar" }
        }
        from(core.tasks.named("jar")) {
            into("runtime/android")
            rename { "jebol-interpreter.jar" }
        }
        PARTS_ON_ANDROID.forEach { name ->
            from(project(":optional:$name").tasks.named("jar")) {
                into("runtime/android-optional")
            }
        }
    }
    gradle.includedBuilds.firstOrNull { it.name == "ios" }?.let { ios ->
        dependsOn(ios.task(":assembleRuntime"), ios.task(":assembleCoreRuntime"))
        from(ios.projectDir.resolve("build/runtime")) {
            include("JebolRuntime.xcframework/**")
            into("runtime/ios")
        }
        from(ios.projectDir.resolve("build/runtime-core")) {
            include("JebolRuntime.xcframework/**")
            into("runtime/ios-core")
        }
    }
    val known = EXTENSIONS.sorted().map { (listOf(it) + platformsWithExtension(it)).joinToString(" ") }
    inputs.property("knownExtensions", known)
    doLast {
        val root = destinationDir
        root.resolve("known-extensions.txt").writeText(known.joinToString("\n", postfix = "\n"))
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

tasks.jar {
    archiveBaseName = "jebol-devtools"
}

(components["java"] as AdhocComponentWithVariants).apply {
    withVariantsFromConfiguration(configurations["testFixturesApiElements"]) { skip() }
    withVariantsFromConfiguration(configurations["testFixturesRuntimeElements"]) { skip() }
}

publishing {
    repositories {
        maven {
            name = "devtools"
            url = uri(core.layout.buildDirectory.dir("devtools-repo"))
        }
    }
}

afterEvaluate {
    publishing.publications.withType<MavenPublication>().named("pluginMaven") {
        artifactId = "jebol-devtools"
    }
}

val publishDevtools = tasks.register("publishDevtools") {
    group = "publishing"
    description = "Publish jebol-devtools and the core it reads app.reb with into build/devtools-repo"
    dependsOn("publishAllPublicationsToDevtoolsRepository", ":publishCorePublicationToDevtoolsRepository")
}

val desktopsLauncher = files(project(":desktop").layout.buildDirectory.dir("classes/java/launcher"))
    .builtBy(":desktop:compileLauncherJava")
val launcher = sourceSets.create("launcher") {
    compileClasspath += desktopsLauncher
}
tasks.named<JavaCompile>(launcher.compileJavaTaskName) {
    options.release.set(8)
    options.compilerArgs.add("-Xlint:-options")
}

val devtoolsJar = tasks.register<Jar>("devtoolsJar") {
    group = "build"
    description = "The build tools as a program: one jar that writes, runs and packages an app, and needs no other file"
    archiveBaseName = "jebol-devtools"
    destinationDirectory = core.layout.buildDirectory.dir("libs")
    from(launcher.output)
    from(desktopsLauncher)
    from(sourceSets.main.get().output) {
        exclude("org/jebol/devtools/gradle/**")
    }
    from(core.tasks.named<Jar>("jar").map { zipTree(it.archiveFile) }) {
        exclude("META-INF/MANIFEST.MF")
    }
    from(files(debugger.layout.buildDirectory.dir("classes/java/main")).builtBy(":debugger:classes"))
    manifest {
        attributes(
            "Main-Class" to "org.jebol.devtools.DevtoolsLauncher",
            "Implementation-Version" to project.version,
        )
    }
}

fun Test.runsTheDevtoolsJar() {
    dependsOn(devtoolsJar)
    systemProperty("jebol.devtoolsJar", devtoolsJar.get().archiveFile.get().asFile.path)
}

tasks.named<Test>("endToEndTests") {
    dependsOn(publishDevtools)
    runsTheDevtoolsJar()
    systemProperty("jebol.exampleApp", core.file("examples/an-app-of-ones-own").path)
    if (installedAppsCollideOn(providers.systemProperty("os.name").get())) {
        maxParallelForks = 1
    }
}

tasks.register<Test>("androidPackagingTests") {
    description = "packageAndroid over a test app, with the Android SDK; run by android/'s androidTests, not allTests"
    runsTheTestsIn(androidPackagingTest, "devtoolsAndroidPackagingTests")
    useJUnitPlatform { excludeTags(TESTS_THAT_RUN_ON_A_PHONE) }
    runsTheDevtoolsJar()
    maxParallelForks = 1
    outputs.upToDateWhen { false }
}

tasks.register<Test>("androidPhoneTests") {
    description = "runApp --android on the phone or emulator named by -Pphone; run by android/'s androidTests, not allTests"
    runsTheTestsIn(androidPackagingTest, "devtoolsAndroidPhoneTests")
    useJUnitPlatform { includeTags(TESTS_THAT_RUN_ON_A_PHONE) }
    systemProperty("jebol.exampleApp", core.file("examples/an-app-of-ones-own").path)
    providers.gradleProperty("phone").orNull?.let { systemProperty("jebol.phone", it) }
    dependsOn(publishDevtools)
    maxParallelForks = 1
    outputs.upToDateWhen { false }
}

tasks.register<Test>("iosPackagingTests") {
    description = "packageIos over a test app, with Xcode, on a Mac; run by ios/'s iosTests, not allTests"
    runsTheTestsIn(iosPackagingTest, "devtoolsIosPackagingTests")
    useJUnitPlatform { excludeTags(TESTS_THAT_RUN_IN_THE_SIMULATOR) }
    runsTheDevtoolsJar()
    maxParallelForks = 1
    outputs.upToDateWhen { false }
}

tasks.register<Test>("iosSimulatorTests") {
    description = "runApp --ios in the open simulator named by -Psimulator; run by ios/'s iosTests, not allTests"
    runsTheTestsIn(iosPackagingTest, "devtoolsIosSimulatorTests")
    useJUnitPlatform { includeTags(TESTS_THAT_RUN_IN_THE_SIMULATOR) }
    systemProperty("jebol.exampleApp", core.file("examples/an-app-of-ones-own").path)
    providers.gradleProperty("simulator").orNull?.let { systemProperty("jebol.simulator", it) }
    dependsOn(publishDevtools)
    maxParallelForks = 1
    outputs.upToDateWhen { false }
}

tasks.register<Test>("windowTests") {
    description = "The end-to-end tests that open a packaged app's real window, in one fork that is not headless"
    runsTheTestsIn(sourceSets["endToEndTest"], "devtoolsWindowTests")
    useJUnitPlatform { includeTags(TESTS_THAT_OPEN_A_REAL_WINDOW) }
    systemProperty("java.awt.headless", "false")
    systemProperty("jebol.exampleApp", core.file("examples/an-app-of-ones-own").path)
    listOf("DISPLAY", "XAUTHORITY", "WAYLAND_DISPLAY", "XDG_RUNTIME_DIR").forEach { name ->
        providers.environmentVariable(name).orNull?.let { environment(name, it) }
    }
    dependsOn(publishDevtools)
    maxParallelForks = 1
    outputs.upToDateWhen { false }
    mustRunAfter("endToEndTests")
}
