package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;

import static org.assertj.core.api.Assertions.assertThat;

class TheGradlePluginNeedsNothingElseEndToEndTest {

    private static final String FROM_ITS_SOURCE = "jebol.pluginRepository";
    private static final String GIVEN_OUT = "jebol.pluginRelease";

    private static List<Path> listPublished(String repository, String ending) throws IOException {
        try (Stream<Path> walked = Files.walk(locate(repository))) {
            return walked.filter(each -> each.toString().endsWith(ending)).sorted().toList();
        }
    }

    private static Path locate(String repository) {
        return Path.of(System.getProperty(repository));
    }

    private static List<Path> listJarsOfClasses(String repository) throws IOException {
        return listPublished(repository, ".jar").stream()
                .filter(each -> !each.toString().endsWith("-sources.jar") && !each.toString().endsWith("-javadoc.jar"))
                .toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {FROM_ITS_SOURCE, GIVEN_OUT})
    @DisplayName("the plugin and the marker Gradle finds it by are all that is published")
    void isPublishedAlone(String repository) throws IOException {
        assertThat(listPublished(repository, ".pom")).extracting(each -> locate(repository).relativize(each).getParent().getParent().toString()
                        .replace('\\', '/'))
                .containsExactly("dev/jebol/devtools/dev.jebol.devtools.gradle.plugin", "dev/jebol/jebol-devtools");
    }

    @ParameterizedTest
    @ValueSource(strings = {FROM_ITS_SOURCE, GIVEN_OUT})
    @DisplayName("neither its POM nor its Gradle metadata names a library to fetch")
    void namesNoLibrary(String repository) throws IOException {
        for (Path pom : listPublished(repository, ".pom")) {
            assertThat(Files.readString(pom)).as(pom.toString()).doesNotContain("jebol-interpreter", "jebol-core");
        }
        List<Path> metadata = listPublished(repository, ".module");
        assertThat(metadata).hasSize(1);
        assertThat(Files.readString(metadata.getFirst())).doesNotContain("dependencies");
    }

    @ParameterizedTest
    @ValueSource(strings = {FROM_ITS_SOURCE, GIVEN_OUT})
    @DisplayName("its jar holds the interpreter it reads an app with, JEBOL's licence and the notice, each once")
    void holdsItsInterpreter(String repository) throws IOException {
        List<Path> jars = listJarsOfClasses(repository);
        assertThat(jars).hasSize(1);
        assertThat(listEntries(jars.getFirst())).contains("dev/jebol/devtools/gradle/JebolDevtoolsPlugin.class")
                .containsOnlyOnce("dev/jebol/application/Interpreter.class")
                .containsOnlyOnce("META-INF/gradle-plugins/dev.jebol.devtools.properties")
                .containsOnlyOnce("META-INF/LICENSE").containsOnlyOnce("META-INF/NOTICE");
    }

    @Test
    @DisplayName("what is given out has the release's number, holds all that the dev tools' jar does, and comes with its sources")
    void isMadeOfTheDevtoolsJar() throws IOException {
        Path given = locate(GIVEN_OUT).resolve("dev/jebol/jebol-devtools").resolve(System.getProperty("jebol.release"));
        String named = "jebol-devtools-" + System.getProperty("jebol.release");

        assertThat(listEntries(given.resolve(named + ".jar")))
                .containsAll(listEntries(Path.of(System.getProperty("jebol.devtoolsJar"))));
        assertThat(listEntries(given.resolve(named + "-sources.jar")))
                .contains("dev/jebol/devtools/gradle/JebolDevtoolsPlugin.java");
    }

    private static List<String> listEntries(Path jar) throws IOException {
        try (JarFile opened = new JarFile(jar.toFile())) {
            return Collections.list(opened.entries()).stream().map(ZipEntry::getName).toList();
        }
    }
}
