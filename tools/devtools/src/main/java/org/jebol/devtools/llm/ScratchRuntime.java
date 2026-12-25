package org.jebol.devtools.llm;

import org.jebol.devtools.Carried;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

record ScratchRuntime(Path folder) implements AutoCloseable {

    private static final String DEV_JAR = "jebol-dev.jar";
    private static final String FULL_JAR = "jebol-full.jar";

    static ScratchRuntime make() {
        try {
            ScratchRuntime made = new ScratchRuntime(Files.createTempDirectory("jebol-asking"));
            Carried.copy("runtime/desktop/" + DEV_JAR, made.devJar());
            Carried.copy("runtime/desktop/" + FULL_JAR, made.folder.resolve(FULL_JAR));
            return made;
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }

    Path devJar() {
        return folder.resolve(DEV_JAR);
    }

    @Override
    public void close() {
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException leftForTheSystem) {
            folder.toFile().deleteOnExit();
        }
    }
}
