import org.gradle.api.Project

private const val NAMED_IN = "tools/buildSrc/src/main/kotlin/JebolPublished.kt"

fun Project.jebolRelease(): String {
    val named = providers.fileContents(rootProject.layout.projectDirectory.file(NAMED_IN)).asText.get()
    val rebol = Regex("""const val JEBOL_VERSION = "(.+)"""").find(named)!!.groupValues[1]
    val release = Regex("""const val JEBOL_RELEASE = "(.+)"""").find(named)!!.groupValues[1]
    return release.replace("\$JEBOL_VERSION", rebol)
}
