package org.jebol.dev;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

final class FilesForSimulator implements ServedApp {

    private static final String START = "jebol-dev/start";

    private final FilesForPhone files;
    private final OpenPages listening = new OpenPages();

    FilesForSimulator(WatchedFiles app) {
        this.files = new FilesForPhone(app);
    }

    @Override
    public Optional<byte[]> read(String name) throws IOException {
        return name.equals(START)
                ? Optional.of(listening.currentStart().getBytes(StandardCharsets.UTF_8))
                : files.read(name);
    }

    @Override
    public Optional<OpenPages> pages() {
        return Optional.of(listening);
    }
}
