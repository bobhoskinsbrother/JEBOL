import org.gradle.api.Project
import org.gradle.api.attributes.java.TargetJvmVersion
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named

const val CORE_JAVA = 21
const val DESKTOP_JAVA = 25

fun Project.resolvesForDesktopJava(suite: SourceSet) {
    configurations.named(suite.runtimeClasspathConfigurationName) {
        attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, DESKTOP_JAVA)
    }
}

fun Project.compilesForDesktopJava(suite: SourceSet) {
    configurations.named(suite.compileClasspathConfigurationName) {
        attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, DESKTOP_JAVA)
    }
    val toolchains = extensions.getByType<JavaToolchainService>()
    tasks.named<JavaCompile>(suite.compileJavaTaskName) {
        javaCompiler.set(toolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(DESKTOP_JAVA)) })
        options.release.set(DESKTOP_JAVA)
    }
}

fun Project.givesRequiredJavaTo(sources: SourceSet, packageName: String) {
    val generated = layout.buildDirectory.dir("generated/java-required")
    val writeJavaRequired = tasks.register("writeJavaRequired") {
        description = "Write the version of Java the desktop is compiled for as a class, for what has to name it"
        inputs.property("version", DESKTOP_JAVA)
        inputs.property("package", packageName)
        outputs.dir(generated)
        doLast {
            val source = generated.get().file("${packageName.replace('.', '/')}/JavaRequired.java").asFile
            source.parentFile.mkdirs()
            source.writeText("""
                package $packageName;

                public final class JavaRequired {

                    public static final int VERSION = $DESKTOP_JAVA;

                    private JavaRequired() {
                    }
                }
            """.trimIndent() + "\n")
        }
    }
    sources.java.srcDir(writeJavaRequired)
}
