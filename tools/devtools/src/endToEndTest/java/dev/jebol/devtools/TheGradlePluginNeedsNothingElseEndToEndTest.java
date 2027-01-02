package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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

    private static final Path REPOSITORY = Path.of(System.getProperty("jebol.pluginRepository"));

    private static List<Path> listPublished(String ending) throws IOException {
        try (Stream<Path> walked = Files.walk(REPOSITORY)) {
            return walked.filter(each -> each.toString().endsWith(ending)).sorted().toList();
        }
    }

    @Test
    @DisplayName("the plugin and the marker Gradle finds it by are all that is published")
    void isPublishedAlone() throws IOException {
        assertThat(listPublished(".pom")).extracting(each -> REPOSITORY.relativize(each).getParent().getParent().toString()
                        .replace('\\', '/'))
                .containsExactly("dev/jebol/devtools/dev.jebol.devtools.gradle.plugin", "dev/jebol/jebol-devtools");
    }

    @Test
    @DisplayName("neither its POM nor its Gradle metadata names a library to fetch")
    void namesNoLibrary() throws IOException {
        for (Path pom : listPublished(".pom")) {
            assertThat(Files.readString(pom)).as(pom.toString()).doesNotContain("jebol-interpreter", "jebol-core");
        }
        List<Path> metadata = listPublished(".module");
        assertThat(metadata).hasSize(1);
        assertThat(Files.readString(metadata.getFirst())).doesNotContain("dependencies");
    }

    @Test
    @DisplayName("its jar holds the interpreter it reads an app with, JEBOL's licence and the notice, each once")
    void holdsItsInterpreter() throws IOException {
        List<Path> jars = listPublished(".jar");
        assertThat(jars).hasSize(1);
        try (JarFile opened = new JarFile(jars.getFirst().toFile())) {
            List<String> held = Collections.list(opened.entries()).stream().map(ZipEntry::getName).toList();

            assertThat(held).contains("dev/jebol/devtools/gradle/JebolDevtoolsPlugin.class")
                    .containsOnlyOnce("dev/jebol/application/Interpreter.class")
                    .containsOnlyOnce("META-INF/LICENSE").containsOnlyOnce("META-INF/NOTICE");
        }
    }
}
