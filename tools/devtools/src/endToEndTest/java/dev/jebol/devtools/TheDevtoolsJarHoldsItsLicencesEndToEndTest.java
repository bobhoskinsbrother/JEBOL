package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

import static org.assertj.core.api.Assertions.assertThat;

class TheDevtoolsJarHoldsItsLicencesEndToEndTest {

    @TempDir
    Path scratch;

    @Test
    @DisplayName("the jar holds JEBOL's licence and the notice of whose work is in it, each once")
    void holdsItsLicences() throws IOException {
        try (JarFile opened = new JarFile(TheDevtoolsJar.aloneIn(scratch).jar().toFile())) {
            List<String> held = Collections.list(opened.entries()).stream().map(ZipEntry::getName).toList();

            assertThat(held).containsOnlyOnce("META-INF/LICENSE").containsOnlyOnce("META-INF/NOTICE");
        }
    }
}
