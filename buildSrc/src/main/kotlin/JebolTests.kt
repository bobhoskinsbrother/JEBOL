import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.gradle.process.CommandLineArgumentProvider
import java.io.File

const val TESTS_THAT_EXHAUST_THE_HEAP = "exhausts-the-heap"
const val TESTS_THAT_OPEN_A_REAL_WINDOW = "opens-a-real-window"
const val DISK_BACKED_TEMPORARY_ROOT = "/var/tmp"
private const val SIXTEEN_BITS_KEEP_THE_PATH_SHORT = 0xffff

val diskBackedTemporaryRoot: File =
    if (File.separatorChar == '/') File(DISK_BACKED_TEMPORARY_ROOT) else File(System.getProperty("java.io.tmpdir"))

val PROJECTS_WITH_SUITES = listOf(":", ":desktop", ":web", ":devtools")
val SUITE_SOURCE_SETS = listOf("unitTest", "functionalTest", "endToEndTest", "networkTest")

val REPOSITORY_FILES_TESTS_READ_BY_PATH = listOf(
    "rebol3-source/src", "examples", "scripts", "editors", "web/site",
)

val SUITE_JVM_ARGUMENTS = listOf("-Xss2m")

val SUITE_SYSTEM_PROPERTIES = mapOf(
    "java.awt.headless" to "true",
    "junit.jupiter.execution.parallel.enabled" to "true",
)

// The core's suites keep the names they always had; a subproject's carry its
// name first, so test-history/ can tell desktopUnitTests from unitTests.
fun Project.suiteResultsName(task: String): String =
    if (this == rootProject) task else name + task.replaceFirstChar(Char::uppercase)

class PlacesOnThisMachine(@get:Internal val arguments: Provider<List<String>>) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = arguments.get()
}

class ClassesTheTestsRead(
    @get:Classpath val directories: FileCollection,
    @get:Internal val property: String,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> =
        listOf("-D$property=" + directories.files.joinToString(File.pathSeparator) { it.path })
}

private fun Project.classesOf(sourceSets: List<String>): FileCollection = files(provider {
    PROJECTS_WITH_SUITES.flatMap { path ->
        val owner = rootProject.project(path)
        val declared = owner.extensions.getByType<SourceSetContainer>()
        sourceSets.mapNotNull { declared.findByName(it)?.output?.classesDirs }
    }
})

fun Test.leavesJvmEvidenceBesideItsResults(dumpsTheHeapWhenItRunsOut: Boolean) {
    val resultsOfThisRun = reports.junitXml.outputLocation.get().asFile
    val jvmEvidence = resultsOfThisRun.resolve("jvm")
    jvmArgumentProviders.add(PlacesOnThisMachine(project.provider {
        listOf(
            "-XX:ErrorFile=$jvmEvidence/hs_err_pid%p.log",
            "-Xlog:gc,gc+init:file=$jvmEvidence/gc-%p.log:time,uptime",
        ) + if (dumpsTheHeapWhenItRunsOut) {
            listOf("-XX:+HeapDumpOnOutOfMemoryError", "-XX:HeapDumpPath=$jvmEvidence")
        } else {
            listOf()
        }
    }))
    doFirst {
        resultsOfThisRun.listFiles { file -> file.name.endsWith(".xml") }.orEmpty().forEach { it.delete() }
        jvmEvidence.deleteRecursively()
        jvmEvidence.mkdirs()
    }
}

fun temporaryFolderFor(checkout: File, taskPath: String): File {
    val folderName = taskPath.trimStart(':').replace(':', '-')
    val checkoutName = Integer.toHexString(checkout.absolutePath.hashCode() and SIXTEEN_BITS_KEEP_THE_PATH_SHORT)
    return File(diskBackedTemporaryRoot, "jebol-${System.getProperty("user.name")}/$checkoutName/$folderName")
}

fun Test.keepsTemporaryFilesOnDisk() {
    val temporaryFolder = temporaryFolderFor(project.rootProject.projectDir, path)
    jvmArgumentProviders.add(PlacesOnThisMachine(project.provider { listOf("-Djava.io.tmpdir=${temporaryFolder.path}") }))
    environment("TMPDIR", temporaryFolder.path)
    doFirst {
        temporaryFolder.deleteRecursively()
        temporaryFolder.mkdirs()
    }
}

fun Project.nameTestTarget() {
    tasks.withType<Test>().configureEach { systemProperty("jebol.target", testTarget()) }
}

fun Project.testTarget(): String {
    val system = providers.systemProperty("os.name").get()
    val named = when {
        system.startsWith("Windows") -> "WINDOWS"
        system.startsWith("Mac") -> "MAC"
        else -> "LINUX"
    }
    return (if (path == ":web") "WEB_" else "DESKTOP_") + named
}

// macOS treats a .app bundle as a single instance: a second launch of
// /Applications/Firefox.app, even with its own profile and -no-remote, is
// coalesced into the first running one, so two browser forks collide and all
// but the first die as the session is created. The web suite therefore runs a
// single fork on a Mac. docs/on-a-mac.md records the reproduction.
fun browsersCollideOn(osName: String): Boolean = osName.startsWith("Mac")

fun installedAppsCollideOn(osName: String): Boolean = osName.startsWith("Mac")

fun Test.runsTheTestsIn(
    suite: SourceSet,
    resultsName: String,
    dumpsTheHeapWhenItRunsOut: Boolean = true,
    memoryEachForkNeeds: Long? = null,
    fewestForks: Int = 1,
) {
    val root = project.rootProject
    group = "verification"
    javaLauncher.set(project.extensions.getByType<JavaToolchainService>()
        .launcherFor { languageVersion.set(JavaLanguageVersion.of(DESKTOP_JAVA)) })
    testClassesDirs = suite.output.classesDirs
    classpath = suite.runtimeClasspath
    // Every suite reads the repository from its root, wherever its project is.
    workingDir = root.projectDir
    reports.junitXml.outputLocation.set(root.layout.buildDirectory.dir("test-results/$resultsName"))
    useJUnitPlatform()
    val jqwikDatabase = root.layout.buildDirectory.file("jqwik-database")
    jvmArgumentProviders.add(PlacesOnThisMachine(jqwikDatabase.map { listOf("-Djqwik.database=${it.asFile.path}") }))
    SUITE_SYSTEM_PROPERTIES.forEach { (name, value) -> systemProperty(name, value) }
    jvmArgumentProviders.add(ClassesTheTestsRead(project.classesOf(listOf("main")), "jebol.mainClassesDirs"))
    jvmArgumentProviders.add(ClassesTheTestsRead(project.classesOf(SUITE_SOURCE_SETS), "jebol.testClassesDirs"))
    // How deep a test can recurse is its thread's stack, and HotSpot takes
    // the default for that from the architecture: 1 MB on x86_64, 2 MB on
    // arm64. call-frames.r3 records a real 3.22.5 answering `dp 500`, which
    // needs about 850 KB measured, so under JUnit's own frames it fits on an
    // arm64 Mac and overflows on an x86_64 one. Pinning it to the larger of
    // the two defaults makes the gate answer the same on both.
    jvmArgs(SUITE_JVM_ARGUMENTS)
    leavesJvmEvidenceBesideItsResults(dumpsTheHeapWhenItRunsOut)
    keepsTemporaryFilesOnDisk()
    maxParallelForks = Runtime.getRuntime().availableProcessors()
    takesForksFromMemoryLeft(memoryEachForkNeeds, fewestForks)
    inputs.dir(root.layout.projectDirectory.dir("corpus"))
        .withPropertyName("corpus")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(REPOSITORY_FILES_TESTS_READ_BY_PATH.map { root.fileTree(it) { exclude("**/build/**", "**/.gradle/**") } })
        .withPropertyName("repositoryFilesTestsReadByPath")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(root.layout.projectDirectory.file("README.md"))
        .withPropertyName("readme")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    testLogging {
        events("failed")
        showStackTraces = true
        exceptionFormat = TestExceptionFormat.FULL
    }
}

fun Test.readsAlsoFrom(what: String, vararg files: Any) {
    inputs.files(*files)
        .withPropertyName(what)
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
