plugins {
    base
    `maven-publish`
    `jvm-toolchains`
}

group = "dev.jebol"
version = jebolRelease()

val core = rootProject
val desktop = evaluationDependsOn(":desktop")
val web = evaluationDependsOn(":web")
val debugger = evaluationDependsOn(":debugger")
val optionalParts = OPTIONAL_PARTS.map { evaluationDependsOn(":optional:$it") }

val calledByHostPrograms = listOf("application", "domain/value", "domain/eval", "adapter/host")
    .map { "dev/jebol/$it/*.java" }

class Library(val name: String, val description: String, val jar: TaskProvider<Jar>,
              val sources: List<FileTree>, val documented: List<String>)

fun javaOf(owner: Project, sourceSet: String = "main"): FileTree =
    owner.extensions.getByType<SourceSetContainer>()[sourceSet].java.asFileTree

val sourcesOfBoth = listOf(javaOf(core), javaOf(desktop, "launcher"))

val libraries = listOf(
    Library("jebol-core", "A REBOL interpreter for the JVM, a port of Rebol 3, with what R3's Core product has",
        desktop.tasks.named<Jar>("coreJar"),
        sourcesOfBoth + listOf(javaOf(desktop).matching { exclude("dev/jebol/adapter/web/**") }), calledByHostPrograms),
    Library("jebol-full", "A REBOL interpreter for the JVM, a port of Rebol 3, with its GUI and all that R3's Bulk product adds",
        desktop.tasks.named<Jar>("fullJar"),
        sourcesOfBoth + listOf(javaOf(desktop), javaOf(web)) + optionalParts.map { javaOf(it) }, calledByHostPrograms),
    Library("jebol-debugger", "Debugs REBOL scripts that run in jebol-core or jebol-full, either of which goes beside it",
        debugger.tasks.named<Jar>("jar"),
        listOf(javaOf(debugger)), listOf("dev/jebol/debug/**/*.java")),
)

val repository = layout.buildDirectory.dir("repository")

publishing {
    publications {
        libraries.forEach { library ->
            val named = library.name.removePrefix("jebol-")
            val sources = tasks.register<Jar>("${named}Sources") {
                description = "The Java that ${library.name} is made of"
                archiveBaseName = library.name
                archiveClassifier = "sources"
                destinationDirectory = layout.buildDirectory.dir("archives")
                duplicatesStrategy = DuplicatesStrategy.FAIL
                from(library.sources)
                holdsLicences()
            }
            val document = tasks.register<Javadoc>("${named}Javadoc") {
                description = "The documentation of what a program calls in ${library.name}"
                source(library.sources)
                include(library.documented)
                classpath = files(library.jar, desktop.tasks.named("fullJar"))
                setDestinationDir(layout.buildDirectory.dir("javadoc/$named").get().asFile)
                javadocTool = javaToolchains.javadocToolFor { languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA) }
                title = "${library.name} $version"
                (options as StandardJavadocDocletOptions).apply {
                    addStringOption("Xdoclint:none", "-quiet")
                    encoding = "UTF-8"
                    noTimestamp()
                    addBooleanOption("-no-fonts", true)
                }
            }
            val documentation = tasks.register<Jar>("${named}Documentation") {
                description = "The documentation of ${library.name}, as Central takes it"
                archiveBaseName = library.name
                archiveClassifier = "javadoc"
                destinationDirectory = layout.buildDirectory.dir("archives")
                from(document)
            }
            create<MavenPublication>(named) {
                artifactId = library.name
                artifact(library.jar)
                artifact(sources)
                artifact(documentation)
                pom {
                    name = library.name
                    description = library.description
                    url = "https://jebol.dev"
                    licenses {
                        license {
                            name = "Apache-2.0"
                            url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                            comments = "META-INF/NOTICE in the jar names the work of others in it, and their licences"
                        }
                    }
                    developers {
                        developer {
                            name = "Ben Hoskins"
                            email = "hello@jebol.dev"
                            url = "https://jebol.dev"
                        }
                    }
                    scm {
                        url = "https://github.com/bobhoskinsbrother/JEBOL"
                        connection = "scm:git:https://github.com/bobhoskinsbrother/JEBOL.git"
                    }
                }
            }
        }
    }
    repositories {
        maven {
            name = "central"
            url = uri(repository)
        }
    }
}

val emptyRepository = tasks.register<Delete>("emptyRepository") {
    delete(repository)
}

tasks.withType<PublishToMavenRepository>().configureEach {
    dependsOn(emptyRepository)
}

tasks.register<Sync>("writeLibraries") {
    group = "publishing"
    description = "Write the libraries a Java project uses into build/central, as Maven Central takes them but for their signatures"
    dependsOn("publishAllPublicationsToCentralRepository")
    from(repository) {
        exclude("**/maven-metadata*")
    }
    into(core.layout.buildDirectory.dir("central"))
}
