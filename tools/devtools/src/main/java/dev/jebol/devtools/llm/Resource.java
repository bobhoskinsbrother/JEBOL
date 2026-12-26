package dev.jebol.devtools.llm;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

final class Resource {

    private Resource() {
    }

    static String read(String name) {
        try (InputStream carried = Resource.class.getResourceAsStream(name)) {
            return new String(carried.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
