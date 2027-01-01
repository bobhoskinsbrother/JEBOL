package dev.jebol.adapter.cli;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@RunsOn(value = DESKTOP_LINUX, because = "the libraries are the same files whichever system writes them")
class AJavaProjectTakesJebolFromARepositoryEndToEndTest {

    private static final Path LIBRARIES = Path.of(System.getProperty("jebol.centralLibraries"));
    private static final String RELEASE = System.getProperty("jebol.release");

    @TempDir
    Path project;

    private static Path fileOf(String library, String ending) {
        return folderOf(library).resolve(library + "-" + RELEASE + ending);
    }

    private static Path folderOf(String library) {
        return LIBRARIES.resolve("dev/jebol").resolve(library).resolve(RELEASE);
    }

    private static List<String> entriesOf(Path archive) throws IOException {
        try (ZipFile opened = new ZipFile(archive.toFile())) {
            return opened.stream().map(Object::toString).toList();
        }
    }

    private static String textIn(Element pom, String name) {
        return pom.getElementsByTagName(name).item(0).getTextContent().strip();
    }

    @ParameterizedTest
    @ValueSource(strings = {"jebol-core", "jebol-full", "jebol-debugger"})
    @DisplayName("each library has its jar, its sources, its documentation and its POM, with the checksums Central reads")
    void hasItsFourFiles(String library) throws IOException {
        for (String ending : List.of(".jar", "-sources.jar", "-javadoc.jar", ".pom")) {
            assertThat(fileOf(library, ending)).isNotEmptyFile();
            assertThat(fileOf(library, ending + ".md5")).isNotEmptyFile();
            assertThat(fileOf(library, ending + ".sha1")).isNotEmptyFile();
        }
        try (Stream<Path> written = Files.walk(LIBRARIES)) {
            assertThat(written.map(each -> each.getFileName().toString()))
                    .noneMatch(name -> name.startsWith("maven-metadata"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"jebol-core", "jebol-full", "jebol-debugger"})
    @DisplayName("each POM says what Central asks of it, and brings nothing else")
    void saysWhatCentralAsks(String library) throws Exception {
        Element pom = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(fileOf(library, ".pom").toFile()).getDocumentElement();

        assertThat(textIn(pom, "groupId")).isEqualTo("dev.jebol");
        assertThat(textIn(pom, "artifactId")).isEqualTo(library);
        assertThat(textIn(pom, "version")).isEqualTo(RELEASE);
        assertThat(textIn(pom, "name")).isNotBlank();
        assertThat(textIn(pom, "description")).isNotBlank();
        assertThat(textIn(pom, "url")).isEqualTo("https://jebol.dev");
        assertThat(textIn(pom, "license")).contains("Apache-2.0");
        assertThat(textIn(pom, "developer")).contains("hello@jebol.dev");
        assertThat(textIn(pom, "scm")).contains("https://github.com/bobhoskinsbrother/JEBOL");
        assertThat(pom.getElementsByTagName("dependency").getLength()).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "jebol-core, dev/jebol/application/Interpreter, dev/jebol/adapter/host/JavaHost",
            "jebol-full, dev/jebol/application/Interpreter, dev/jebol/optional/view/MaterialSchemeNative",
            "jebol-debugger, dev/jebol/debug/DebugSession, dev/jebol/debug/DebugSession"})
    @DisplayName("the sources are there to step into, licences with them, and the documentation has the class a program starts with")
    void holdsSourcesAndDocumentation(String library, String documented, String inSources) throws IOException {
        assertThat(entriesOf(fileOf(library, "-sources.jar")))
                .contains(documented + ".java", inSources + ".java", "META-INF/LICENSE", "META-INF/NOTICE");
        assertThat(entriesOf(fileOf(library, "-javadoc.jar"))).contains(documented + ".html", "index.html");
    }

    @ParameterizedTest
    @ValueSource(strings = {"jebol-core", "jebol-full"})
    @DisplayName("a project outside this one takes either from a repository, with the debugger beside it, and runs a script")
    void runsInAProjectOfItsOwn(String library) throws Exception {
        Files.writeString(project.resolve("settings.gradle"), "rootProject.name = 'outside'\n");
        Files.writeString(project.resolve("build.gradle"), """
                plugins { id 'application' }
                repositories { maven { url = uri('%s') } }
                dependencies {
                    implementation 'dev.jebol:%s:%s'
                    implementation 'dev.jebol:jebol-debugger:%s'
                }
                application { mainClass = 'Outside' }
                """.formatted(LIBRARIES.toUri(), library, RELEASE, RELEASE));
        Path source = Files.createDirectories(project.resolve("src/main/java")).resolve("Outside.java");
        Files.writeString(source, """
                import dev.jebol.adapter.host.JavaHost;
                import dev.jebol.application.Interpreter;

                public class Outside {
                    public static void main(String[] arguments) throws Exception {
                        Class.forName("dev.jebol.debug.DebugSession");
                        try (Interpreter interpreter = new JavaHost().create()) {
                            System.out.println("returned " + interpreter.run("1 + 2").asHostValue());
                        }
                    }
                }
                """);

        ProcessBuilder building = new ProcessBuilder(Path.of("gradlew").toAbsolutePath().toString(),
                "-p", project.toString(), "--offline", "--no-daemon", "--console=plain", "--quiet", "run")
                .redirectErrorStream(true);
        building.environment().put("JAVA_HOME", System.getProperty("java.home"));
        Process built = building.start();
        built.getOutputStream().close();
        String printed = new String(built.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(built.waitFor()).as(printed).isZero();
        assertThat(printed.lines()).contains("returned 3");
    }
}
