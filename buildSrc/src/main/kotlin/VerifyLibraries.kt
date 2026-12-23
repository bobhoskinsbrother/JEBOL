import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.security.MessageDigest
import java.util.HexFormat

abstract class VerifyLibraries : DefaultTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val libraries: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pinned: ConfigurableFileCollection

    @get:OutputFile
    abstract val verified: RegularFileProperty

    @TaskAction
    fun verify() {
        val found = libraries.files.map { "${digest(it)}  ${it.name}" }.sorted()
        val expected = pinned.files.filter { it.isFile }.flatMap { it.readLines() }.filter { it.isNotBlank() }.sorted()
        if (found != expected) {
            throw GradleException("the library jars are not the ones ${pinned.singleFile} pins, by SHA-256.\n"
                    + "Not pinned: ${found - expected.toSet()}\nPinned and absent: ${expected - found.toSet()}")
        }
        verified.get().asFile.writeText(found.joinToString("\n", postfix = "\n"))
    }

    private fun digest(file: File): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.readBytes()))
}
