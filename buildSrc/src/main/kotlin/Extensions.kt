val EXTENSIONS_THE_SITE_CARRIES = listOf(
    "easing", "blurhash", "mathpresso", "deflate", "zlib-ng", "zstd", "bzip2", "brotli", "blend2d",
)

val EXTENSIONS = listOf("sqlite", "postgres", "vault") + EXTENSIONS_THE_SITE_CARRIES

val EXTENSIONS_WITH_NO_OUTSIDE_LIBRARY = EXTENSIONS_THE_SITE_CARRIES + "vault"

val EXTENSIONS_ON_THE_WEB = listOf("sqlite") + EXTENSIONS_THE_SITE_CARRIES

val EXTENSIONS_ON_ANDROID = listOf("sqlite")

fun platformsWithExtension(name: String) =
    listOf("linux", "macos", "windows") +
        (if (name in EXTENSIONS_ON_THE_WEB) listOf("web") else emptyList()) +
        (if (name in EXTENSIONS_ON_ANDROID) listOf("android") else emptyList())
