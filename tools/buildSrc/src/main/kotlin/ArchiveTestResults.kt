import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.xml.parsers.DocumentBuilderFactory

@DisableCachingByDefault(because = "it keeps the results of one run")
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
        val archived = history.get().dir("$stamp-tools").asFile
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
