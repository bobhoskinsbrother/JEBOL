import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.kotlin.dsl.getByType
import org.gradle.process.CommandLineArgumentProvider
import java.io.File

const val TESTS_THAT_OPEN_A_REAL_WINDOW = "opens-a-real-window"
const val TESTS_THAT_RUN_ON_A_PHONE = "runs-on-a-phone"
const val TESTS_THAT_RUN_IN_THE_SIMULATOR = "runs-in-the-simulator"

val SUITE_SOURCE_SETS = listOf("unitTest", "functionalTest", "endToEndTest")

val DESKTOP_SESSION = listOf("DISPLAY", "XAUTHORITY", "WAYLAND_DISPLAY", "XDG_RUNTIME_DIR")

val TEST_LIBRARIES = listOf(
    "org.junit.jupiter:junit-jupiter:5.11.4",
    "net.jqwik:jqwik:1.9.2",
    "org.assertj:assertj-core:3.26.3",
    "org.seleniumhq.selenium:selenium-java:4.55.0",
)

private const val DISK_BACKED_TEMPORARY_ROOT = "/var/tmp"
private const val SIXTEEN_BITS_KEEP_THE_PATH_SHORT = 0xffff

class PlacesOnThisMachine(@get:Internal val arguments: Provider<List<String>>) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = arguments.get()
}

fun Project.testTarget(): String {
    val system = providers.systemProperty("os.name").get()
    return "DESKTOP_" + when {
        system.startsWith("Windows") -> "WINDOWS"
        system.startsWith("Mac") -> "MAC"
        else -> "LINUX"
    }
}

fun installedAppsCollideOn(osName: String): Boolean = osName.startsWith("Mac")

private fun temporaryFolderFor(checkout: File, taskPath: String): File {
    val root = if (File.separatorChar == '/') File(DISK_BACKED_TEMPORARY_ROOT) else File(System.getProperty("java.io.tmpdir"))
    val checkoutName = Integer.toHexString(checkout.absolutePath.hashCode() and SIXTEEN_BITS_KEEP_THE_PATH_SHORT)
    return File(root, "jebol-${System.getProperty("user.name")}/$checkoutName/" + taskPath.trimStart(':').replace(':', '-'))
}

private fun Test.leavesJvmEvidenceBesideItsResults() {
    val results = reports.junitXml.outputLocation.get().asFile
    val evidence = results.resolve("jvm")
    jvmArgumentProviders.add(PlacesOnThisMachine(project.provider {
        listOf(
            "-XX:ErrorFile=$evidence/hs_err_pid%p.log",
            "-Xlog:gc,gc+init:file=$evidence/gc-%p.log:time,uptime",
            "-XX:+HeapDumpOnOutOfMemoryError",
            "-XX:HeapDumpPath=$evidence",
        )
    }))
    doFirst {
        results.listFiles { file -> file.name.endsWith(".xml") }.orEmpty().forEach { it.delete() }
        evidence.deleteRecursively()
        evidence.mkdirs()
    }
}

private fun Test.keepsTemporaryFilesOnDisk() {
    val folder = temporaryFolderFor(project.rootProject.projectDir, path)
    jvmArgumentProviders.add(PlacesOnThisMachine(project.provider { listOf("-Djava.io.tmpdir=${folder.path}") }))
    environment("TMPDIR", folder.path)
    doFirst {
        folder.deleteRecursively()
        folder.mkdirs()
    }
    doLast {
        folder.deleteRecursively()
    }
}

fun Test.opensRealWindows() {
    useJUnitPlatform { includeTags(TESTS_THAT_OPEN_A_REAL_WINDOW) }
    systemProperty("java.awt.headless", "false")
    DESKTOP_SESSION.forEach { name ->
        project.providers.environmentVariable(name).orNull?.let { environment(name, it) }
    }
    maxParallelForks = 1
    outputs.upToDateWhen { false }
    mustRunAfter("endToEndTests")
}

fun Test.runsTheTestsIn(suite: SourceSet, memoryEachForkNeeds: Long? = null, fewestForks: Int = 1) {
    val root = project.rootProject
    group = "verification"
    javaLauncher.set(project.extensions.getByType<JavaToolchainService>()
        .launcherFor { languageVersion.set(JavaLanguageVersion.of(DESKTOP_JAVA)) })
    testClassesDirs = suite.output.classesDirs
    classpath = suite.runtimeClasspath
    workingDir = root.projectDir
    reports.junitXml.outputLocation.set(
        root.layout.buildDirectory.dir("test-results/${project.name}${name.replaceFirstChar(Char::uppercase)}"))
    useJUnitPlatform()
    val jqwikDatabase = root.layout.buildDirectory.file("jqwik-database")
    jvmArgumentProviders.add(PlacesOnThisMachine(jqwikDatabase.map { listOf("-Djqwik.database=${it.asFile.path}") }))
    systemProperty("java.awt.headless", "true")
    systemProperty("junit.jupiter.execution.parallel.enabled", "true")
    systemProperty("jebol.target", project.testTarget())
    systemProperty("jebol.requirementsMustBeMet", project.providers.gradleProperty("requirementsMustBeMet").getOrElse("false"))
    jvmArgs("-Xss2m")
    if (project.providers.systemProperty("os.name").get().startsWith("Mac")) {
        jvmArgs("--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED")
    }
    leavesJvmEvidenceBesideItsResults()
    keepsTemporaryFilesOnDisk()
    environment("SE_AVOID_STATS", "true")
    maxParallelForks = Runtime.getRuntime().availableProcessors()
    takesForksFromMemoryLeft(memoryEachForkNeeds, fewestForks)
    testLogging {
        events("failed")
        showStackTraces = true
        exceptionFormat = TestExceptionFormat.FULL
    }
}
