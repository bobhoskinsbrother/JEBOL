plugins {
    id("jebol-java")
    id("jebol-suites")
    application
}

val core = rootProject

dependencies {
    implementation(core)
    implementation(project(":web"))
    compileOnly(project(":optional:image-codecs"))
    "unitTestImplementation"(project(":optional:image-codecs"))
}

val mergeOptionalParts = tasks.register("mergeOptionalParts") {
    group = "build"
    description = "Write jebol-full's services files, naming everything its optional parts provide"
    val merged = layout.buildDirectory.dir("generated/optional-parts")
    val declaredByService = OPTIONAL_PART_SERVICES.associateWith { service ->
        OPTIONAL_PARTS.map { core.file("optional/$it/src/main/resources/$service") }
    }
    inputs.files(declaredByService.values).withPropertyName("servicesFiles")
    outputs.dir(merged)
    doLast {
        declaredByService.forEach { (service, declared) ->
            val listing = merged.get().file(service).asFile
            listing.parentFile.mkdirs()
            listing.writeText(declared.filter { it.isFile }
                .flatMap { it.readLines() }
                .map(String::trim)
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .joinToString("\n", postfix = "\n"))
        }
    }
}

tasks.jar {
    archiveBaseName = "jebol-desktop"
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(DESKTOP_JAVA)
}

val launcher = sourceSets.create("launcher")

tasks.named<JavaCompile>(launcher.compileJavaTaskName) {
    options.release.set(8)
    options.compilerArgs.add("-Xlint:-options")
}

application {
    mainClass = "org.jebol.adapter.cli.JebolLauncher"
    applicationName = "jebol"
    applicationDefaultJvmArgs = listOf("-Djava.awt.headless=true", "--enable-native-access=ALL-UNNAMED")
}

val jarsPutBeside = EXTENSIONS.flatMap { listOf("jebol-$it.jar", "jebol-$it/jebol-$it.jar") }

fun wholeJar(name: String, what: String, contents: Jar.() -> Unit) =
    tasks.register<Jar>("${name}Jar") {
        group = "build"
        description = "$what, in one jar that starts on its own"
        archiveBaseName = "jebol-$name"
        destinationDirectory = core.layout.buildDirectory.dir("libs")
        duplicatesStrategy = DuplicatesStrategy.FAIL
        from(launcher.output)
        from(core.tasks.named<Jar>("jar").map { zipTree(it.archiveFile) }) {
            exclude("META-INF/MANIFEST.MF")
        }
        contents()
        manifest {
            attributes(
                "Main-Class" to application.mainClass.get(),
                "Class-Path" to jarsPutBeside.joinToString(" "),
                "Enable-Native-Access" to "ALL-UNNAMED",
                "Add-Exports" to "java.desktop/com.apple.eawt.event",
            )
        }
    }

val coreJar = wholeJar("core", "What R3's Core product has, with the command line") {
    from(sourceSets.main.get().output) {
        exclude("org/jebol/adapter/web/**")
    }
}

val fullJar = wholeJar("full", "The core, everything R3's Bulk product adds, windows and the page") {
    from(sourceSets.main.get().output)
    from(project(":web").tasks.named<Jar>("jar").map { zipTree(it.archiveFile) }) {
        exclude("META-INF/MANIFEST.MF")
    }
    OPTIONAL_PARTS.forEach { name ->
        from(project(":optional:$name").tasks.named<Jar>("jar").map { zipTree(it.archiveFile) }) {
            exclude("META-INF/MANIFEST.MF", *OPTIONAL_PART_SERVICES.toTypedArray())
        }
    }
    from(mergeOptionalParts)
}

tasks.jar {
    finalizedBy(coreJar, fullJar)
}

tasks.named<CreateStartScripts>("startScripts") {
    classpath = files(fullJar)
}

val vsCodeExtension = tasks.register<Zip>("vsCodeExtension") {
    group = "build"
    description = "The extension that debugs REBOL in VS Code, with its highlighting, as VS Code installs one"
    archiveFileName = "jebol-vscode-${project.version}.vsix"
    destinationDirectory = core.layout.buildDirectory.dir("editors")
    val packaging = setOf("extension.vsixmanifest", "[Content_Types].xml")
    from(core.file("editors/vscode-jebol")) {
        include { it.name in packaging }
    }
    into("extension") {
        from(core.file("editors/vscode-jebol")) {
            exclude { it.name in packaging }
        }
        from(core.file("LICENSE"))
        from(core.file("editors/Rebol.tmbundle/Syntaxes")) {
            into("syntaxes")
        }
    }
}

distributions {
    named("main") {
        distributionBaseName = "jebol"
        contents {
            exclude("jebol-interpreter-*.jar", "jebol-web-*.jar", "jebol-desktop-*.jar")
            into("lib") {
                from(coreJar, fullJar)
                from(core.layout.buildDirectory.file("libs/jebol-dev-${project.version}.jar"))
            }
            EXTENSIONS_WITH_NO_OUTSIDE_LIBRARY.forEach { name ->
                into("extensions/jebol-$name") {
                    from(core.file("extensions/$name/build/jebol-extension"))
                }
            }
            from(core.files("LICENSE", "NOTICE"))
            into("editors") {
                from(vsCodeExtension)
                from(core.file("editors")) {
                    exclude("vscode-jebol")
                }
            }
            from(core.file("docs")) {
                into("docs")
                exclude("project", "assets/project-menu.js")
            }
        }
    }
}

tasks.named<Sync>("installDist") {
    destinationDir = core.layout.buildDirectory.dir("install/jebol").get().asFile
}

listOf("installDist", "distZip", "distTar").forEach { distribution ->
    tasks.named(distribution) {
        dependsOn(":dev:devJar")
        EXTENSIONS_WITH_NO_OUTSIDE_LIBRARY.forEach { dependsOn(":extensions:$it:assembleExtension") }
    }
}

listOf("distZip", "distTar").forEach { archive ->
    tasks.named<AbstractArchiveTask>(archive) {
        destinationDirectory = core.layout.buildDirectory.dir("distributions")
        dependsOn(":devtools:devtoolsJar", ":devtools-app:devtoolsAppJar")
        into("jebol-${project.version}/lib") {
            from(core.layout.buildDirectory.file("libs/jebol-devtools-${project.version}.jar"))
            from(core.layout.buildDirectory.file("libs/jebol-devtools-app-${project.version}.jar"))
        }
    }
}

tasks.named<JavaExec>("run") {
    standardInput = System.`in`
    workingDir = core.layout.projectDirectory.asFile
}

if (providers.systemProperty("os.name").get().startsWith("Mac")) {
    tasks.withType<Test>().configureEach {
        jvmArgs("--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED")
    }
}

tasks.register<JavaExec>("pairAnOnvifCamera") {
    description = "Serves the tests' ONVIF camera and pairs it to Windows until its input closes, for the app stage"
    classpath = sourceSets["testFixtures"].runtimeClasspath
    mainClass = "org.jebol.adapter.host.APairedOnvifCamera"
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    standardInput = System.`in`
}

dependencies {
    listOf("unitTest", "functionalTest", "endToEndTest", "networkTest", "testFixtures").forEach { suite ->
        add("${suite}Implementation", testFixtures(project(":web")))
    }
    listOf("unitTest", "functionalTest", "endToEndTest", "networkTest").forEach { suite ->
        add("${suite}Implementation", launcher.output)
    }
    "endToEndTestImplementation"(project(":extensions:blend2d"))
    OPTIONAL_PARTS.forEach { "functionalTestRuntimeOnly"(project(":optional:$it")) }
    OPTIONAL_PARTS.forEach { "endToEndTestRuntimeOnly"(project(":optional:$it")) }
}

tasks.named<Test>("endToEndTests") {
    dependsOn(":web:buildWasmGC", ":web:assembleSite", "installDist", coreJar, fullJar)
    EXTENSIONS.forEach { dependsOn(":extensions:$it:assembleExtension") }
    systemProperty(
        "jebol.olderJavaHome",
        javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(CORE_JAVA) }
            .get().metadata.installationPath.asFile.path,
    )
    for (supported in listOf(DESKTOP_JAVA)) {
        systemProperty(
            "jebol.java${supported}Home",
            javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(supported) }
                .get().metadata.installationPath.asFile.path,
        )
    }
}

val windowsTryLauncher = configurations.create("windowsTryLauncher") {
    isCanBeConsumed = false
}

dependencies {
    "windowsTryLauncher"("org.junit.platform:junit-platform-console-standalone:1.11.4")
}

val coreSourceSets = core.extensions.getByType<SourceSetContainer>()
val windowsTryClasspath = files(
    coreSourceSets["functionalTest"].runtimeClasspath,
    sourceSets["unitTest"].runtimeClasspath,
    sourceSets["functionalTest"].runtimeClasspath,
)
val windowsTryEntries = windowsTryClasspath.elements.map { entries ->
    entries.map { it.asFile }.filter { it.exists() && !isCarriedByTheConsoleLauncher(it.name) }
}

val mergeWindowsTryServices = tasks.register("mergeWindowsTryServices") {
    group = "build"
    description = "Merge every services file on the Windows try bundle's classpath into one of each"
    val merged = layout.buildDirectory.dir("generated/windows-try-services")
    val entries = windowsTryEntries
    inputs.files(windowsTryClasspath).withPropertyName("classpath")
    outputs.dir(merged)
    doLast {
        val found = entries.get().filterNot { isOptionalPart(it.name) }.flatMap { servicesNamedIn(it) }
        val folder = merged.get().asFile.resolve("META-INF/services")
        folder.deleteRecursively()
        folder.mkdirs()
        mergedServices(found).forEach { (service, providers) ->
            folder.resolve(service).writeText(providers.joinToString("\n", postfix = "\n"))
        }
    }
}

interface ArchivesForTheWindowsTryJar {
    @get:Inject
    val archives: ArchiveOperations
}

val windowsTryArchives = objects.newInstance<ArchivesForTheWindowsTryJar>().archives

val windowsTryJar = tasks.register<Jar>("windowsTryJar") {
    group = "build"
    description = "The desktop's unit and functional tests and the core's functional tests, with every library but JUnit's"
    archiveFileName = "jebol-tests.jar"
    destinationDirectory = layout.buildDirectory.dir("windows-try-jar")
    isZip64 = true
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    val archives = windowsTryArchives
    from(windowsTryEntries.map { entries -> entries.map { if (it.isDirectory) it else archives.zipTree(it) } }) {
        exclude(
            "META-INF/MANIFEST.MF", "META-INF/services/**", "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA",
            "module-info.class", "META-INF/versions/*/module-info.class",
        )
    }
    from(mergeWindowsTryServices)
}

val projectsWhoseClassesAreScanned =
    listOf(core, project(":desktop"), project(":web"), project(":debugger"), project(":dev"), project(":devtools"))

tasks.register<Sync>("windowsTryBundle") {
    group = "build"
    description = "The tests CI runs on Windows, in one jar beside JUnit's console launcher and the files they read"
    into(core.layout.buildDirectory.dir("windows-try"))
    from(windowsTryJar)
    from(windowsTryLauncher) {
        rename { "junit-platform-console-standalone.jar" }
    }
    into("tree") {
        from(core.layout.projectDirectory) {
            TRY_BUNDLE_TREE.forEach { include(if (core.file(it).isDirectory) "$it/**" else it) }
            exclude("**/build/**", "**/.gradle/**")
        }
    }
    projectsWhoseClassesAreScanned.forEach { owner ->
        into("classes/main/${owner.name}") {
            from(owner.extensions.getByType<SourceSetContainer>()["main"].output.classesDirs)
        }
    }
    val options = layout.buildDirectory.dir("generated/windows-try-options")
    doFirst {
        val folder = options.get().asFile
        folder.mkdirs()
        folder.resolve("jvm-options.txt").writeText(tryBundleJvmOptions().joinToString("\n", postfix = "\n"))
        folder.resolve("launcher-options.txt").writeText(tryBundleLauncherOptions().joinToString("\n", postfix = "\n"))
    }
    from(options)
}

tasks.register<Test>("desktopWindowTests") {
    description = "The end-to-end tests that open a real desktop window, in one fork that is not headless"
    runsTheTestsIn(sourceSets["endToEndTest"], "desktopWindowTests")
    useJUnitPlatform { includeTags(TESTS_THAT_OPEN_A_REAL_WINDOW) }
    systemProperty("java.awt.headless", "false")
    listOf("DISPLAY", "XAUTHORITY", "WAYLAND_DISPLAY").forEach { name ->
        providers.environmentVariable(name).orNull?.let { environment(name, it) }
    }
    maxParallelForks = 1
    outputs.upToDateWhen { false }
    mustRunAfter("endToEndTests")
}
