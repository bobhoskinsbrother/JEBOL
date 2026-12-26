import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.FileTree
import org.gradle.api.provider.Provider
import javax.inject.Inject

const val JEBOL_VERSION = "3.22.5"
const val JEBOL_RELEASE = "$JEBOL_VERSION.1"

fun jebol(name: String) = "dev.jebol:$name:$JEBOL_VERSION"

fun jebolArchive(name: String) = "dev.jebol:$name:$JEBOL_VERSION@zip"

interface Archives {
    @get:Inject
    val operations: ArchiveOperations
}

fun Project.contentsOf(archives: Configuration): Provider<List<FileTree>> {
    val operations = objects.newInstance(Archives::class.java).operations
    return archives.elements.map { files -> files.map { operations.zipTree(it) } }
}
