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
