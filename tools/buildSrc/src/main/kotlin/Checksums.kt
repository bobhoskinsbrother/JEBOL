import java.io.File
import java.security.MessageDigest
import java.util.HexFormat

fun writeChecksumBeside(file: File) {
    val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
    file.resolveSibling("${file.name}.sha256").writeText("${HexFormat.of().formatHex(digest)}  ${file.name}\n")
}
