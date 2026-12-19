val CARRIED_EXTENSIONS = listOf(
    "easing", "blurhash", "mathpresso", "deflate", "zlib-ng", "zstd", "bzip2", "brotli", "blend2d",
)

val EXTENSIONS_AN_APP_CAN_REQUIRE = listOf("sqlite") + CARRIED_EXTENSIONS

val EVERY_EXTENSION = listOf("postgres") + EXTENSIONS_AN_APP_CAN_REQUIRE
