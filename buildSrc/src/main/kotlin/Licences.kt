import org.gradle.api.Project
import org.gradle.api.file.CopySpec
import org.gradle.jvm.tasks.Jar

private val LICENCES = listOf("LICENSE", "NOTICE")

fun Jar.holdsLicences() {
    metaInf { from(project.rootProject.files(LICENCES)) }
}

fun CopySpec.putLicencesBeside(project: Project) {
    from(project.rootProject.files(LICENCES)) {
        rename { "JEBOL-$it.txt" }
    }
}
