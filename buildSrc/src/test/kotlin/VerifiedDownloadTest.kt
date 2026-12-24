import org.gradle.api.GradleException
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class VerifiedDownloadTest {

    @TempDir
    lateinit var folder: File

    private val abc = "abc"
    private val digestOfAbc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    private fun <T> serving(quietConnections: Int, body: String = abc, test: (URI, AtomicInteger) -> T): T {
        val asked = AtomicInteger()
        val held = mutableListOf<Socket>()
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                while (!server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    held += client
                    val quiet = asked.incrementAndGet() <= quietConnections
                    val sent = if (quiet) body.take(1) else body
                    client.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\n\r\n$sent".toByteArray())
                    client.getOutputStream().flush()
                }
            }
            try {
                return test(URI("http://${server.inetAddress.hostAddress}:${server.localPort}/file.zip"), asked)
            } finally {
                held.forEach(Socket::close)
            }
        }
    }

    private fun download(address: URI, sha256: String = digestOfAbc) =
        VerifiedDownload(address, sha256, longestSilence = Duration.ofMillis(300))

    @Test
    fun `a server that goes quiet halfway is asked again`() = serving(quietConnections = 1) { address, asked ->
        val archive = folder.resolve("kept/file.zip")
        download(address).fetchTo(archive)
        assertEquals(abc, archive.readText())
        assertEquals(2, asked.get())
    }

    @Test
    fun `a server that stays quiet fails the build and leaves nothing behind`() = serving(quietConnections = 99) { address, asked ->
        assertFailsWith<GradleException> { download(address).fetchTo(folder.resolve("file.zip")) }
        assertEquals(3, asked.get())
        assertEquals(emptyList(), folder.list()!!.toList())
    }

    @Test
    fun `a file that is here and is the pinned one is not fetched again`() = serving(quietConnections = 0) { address, asked ->
        val archive = folder.resolve("file.zip").apply { writeText(abc) }
        download(address).fetchTo(archive)
        assertEquals(0, asked.get())
    }

    @Test
    fun `a file that is not the pinned one is refused, and what was here before is kept`() = serving(quietConnections = 0, body = "abd") { address, _ ->
        val archive = folder.resolve("file.zip").apply { writeText("before") }
        assertFailsWith<GradleException> { download(address).fetchTo(archive) }
        assertEquals("before", archive.readText())
    }
}
