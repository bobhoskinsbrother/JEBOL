import org.gradle.api.GradleException
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.time.Duration
import java.util.HexFormat

class VerifiedDownload(
    private val address: URI,
    private val sha256: String,
    private val longestSilence: Duration = Duration.ofSeconds(30),
    private val attempts: Int = 3,
) {

    fun fetchTo(archive: File) {
        if (archive.isFile && digest(archive) == sha256) {
            return
        }
        archive.parentFile.mkdirs()
        val partial = Files.createTempFile(archive.parentFile.toPath(), archive.name, ".partial").toFile()
        try {
            copyWithRetries(partial)
            val found = digest(partial)
            if (found != sha256) {
                throw GradleException("$address has SHA-256 $found, not the pinned $sha256")
            }
            Files.move(partial.toPath(), archive.toPath(), REPLACE_EXISTING)
        } finally {
            partial.delete()
        }
    }

    private fun copyWithRetries(target: File) {
        val failures = mutableListOf<IOException>()
        while (failures.size < attempts) {
            try {
                return copyOnce(target)
            } catch (failure: IOException) {
                failures += failure
            }
        }
        throw GradleException("$address could not be read in $attempts attempts: ${failures.joinToString { it.toString() }}")
    }

    private fun copyOnce(target: File) {
        val connection = address.toURL().openConnection()
        connection.connectTimeout = longestSilence.toMillis().toInt()
        connection.readTimeout = longestSilence.toMillis().toInt()
        connection.getInputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
    }

    private fun digest(file: File): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.readBytes()))
}
