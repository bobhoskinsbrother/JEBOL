package dev.jebol.dev;

import java.io.IOException;
import java.util.Optional;

interface ServedApp {

    Optional<byte[]> read(String name) throws IOException;

    Optional<OpenPages> pages();

    default Optional<EditorsPages> editorsPages() {
        return Optional.empty();
    }
}
