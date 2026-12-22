val OPTIONAL_PARTS = listOf(
    "lzw", "crush", "lzav", "lz4", "lzma", "brotli",
    "mysql", "daytime", "whois", "colors", "prebol",
    "csv", "xml", "html-entities", "plist", "bbcode", "wav", "ico", "swf", "pdf",
    "form-oid", "png-filter", "image-natives", "image-codecs",
    "checksums", "bases", "ciphers", "curves", "delect", "midi", "view", "product",
)

val PARTS_THE_PHONES_CARRY = listOf("image-codecs", "delect", "view")

val PARTS_WHOSE_TESTS_RUN_ON_ANDROID = listOf("delect", "view")

val OPTIONAL_PART_SERVICES = listOf(
    "META-INF/services/org.jebol.domain.eval.OptionalCompression",
    "META-INF/services/org.jebol.domain.eval.OptionalNatives",
    "META-INF/services/org.jebol.domain.eval.OptionalCodec",
    "META-INF/services/org.jebol.domain.eval.OptionalDigests",
    "META-INF/services/org.jebol.domain.eval.OptionalBase",
    "META-INF/services/org.jebol.domain.cipher.OptionalCiphers",
    "META-INF/services/org.jebol.domain.eval.crypto.OptionalCurves",
    "META-INF/services/org.jebol.domain.eval.ports.OptionalSchemeActor",
    "META-INF/services/org.jebol.application.OptionalLibraryFile",
    "META-INF/services/org.jebol.domain.eval.OptionalProduct",
)
