private val WEB_SETUP = Regex("""(?m)^\s*web\s*\[""")

fun whyNoSiteCanCarry(jar: String, descriptor: String): String? =
    if (WEB_SETUP.containsMatchIn(descriptor)) {
        null
    } else {
        "$jar has no web setup in META-INF/jebol/extension.reb, so a site cannot carry it"
    }
