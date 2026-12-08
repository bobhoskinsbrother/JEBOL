package org.jebol.adapter.host;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "it reads the repository's sources, which are the same everywhere")
class AWindowsCallbackIsBuiltOnlyBySingleThreadCallbackTest {

    private static final Path HOST_ADAPTERS = Path.of("desktop/src/main/java/org/jebol/adapter/host");

    private static List<String> filesSaying(String text) throws IOException {
        try (Stream<Path> files = Files.list(HOST_ADAPTERS)) {
            return files.filter(file -> read(file).contains(text))
                    .map(file -> file.getFileName().toString())
                    .sorted()
                    .toList();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }

    @Test
    @DisplayName("a COM object Windows calls back is built only by SingleThreadCallback, which hands Windows a proxy to it")
    void objectsAreBuiltBySingleThreadCallback() throws IOException {
        assertThat(filesSaying("WinRt.object(")).isEmpty();
        assertThat(filesSaying("makeCallbackObject(")).containsExactly("SingleThreadCallback.java");
    }

    @Test
    @DisplayName("an upcall stub is made only where its thread is known: WinRt's for SingleThreadCallback, the Mac's, and the service host's")
    void upcallStubsAreMadeWhereTheirThreadIsKnown() throws IOException {
        assertThat(Set.copyOf(filesSaying("upcallStub("))).isEqualTo(Set.of("WinRt.java", "ObjC.java",
                "WindowsServiceHost.java"));
    }
}
