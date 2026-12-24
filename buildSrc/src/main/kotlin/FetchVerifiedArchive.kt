import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.net.URI
import java.util.zip.ZipInputStream

abstract class FetchVerifiedArchive : DefaultTask() {

    @get:Input
    abstract val address: Property<String>

    @get:Input
    abstract val sha256: Property<String>

    @get:Input
    abstract val entries: ListProperty<String>

    @get:Internal
    abstract val download: RegularFileProperty

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    @TaskAction
    fun fetch() {
        val archive = download.get().asFile
        VerifiedDownload(URI(address.get()), sha256.get()).fetchTo(archive)
        val wanted = entries.get().toSet()
        val written = mutableSetOf<String>()
        val folder = destination.get().asFile
        folder.deleteRecursively()
        folder.mkdirs()
        ZipInputStream(archive.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                if (entry.name in wanted) {
                    folder.resolve(entry.name.substringAfterLast('/')).writeBytes(zip.readBytes())
                    written += entry.name
                }
            }
        }
        if (written != wanted) {
            throw GradleException("${address.get()} has none of ${wanted - written}")
        }
    }
}
