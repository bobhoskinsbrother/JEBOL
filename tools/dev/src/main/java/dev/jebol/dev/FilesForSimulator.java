package dev.jebol.dev;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

final class FilesForSimulator implements ServedApp {

    private static final String START = "jebol-dev/start";
    private static final String DEBUGGED = "jebol-dev/debugged";

    private final FilesForPhone files;
    private final OpenPages listening = new OpenPages();
    private final Optional<EditorsPages> editorsPages;

    FilesForSimulator(WatchedFiles app, Optional<EditorsPages> editorsPages) {
        this.files = new FilesForPhone(app);
        this.editorsPages = editorsPages;
    }

    @Override
    public Optional<byte[]> read(String name) throws IOException {
        return switch (name) {
            case START -> Optional.of(listening.currentStart().getBytes(StandardCharsets.UTF_8));
            case DEBUGGED -> editorsPages.map(EditorsPages::introduceNextPage)
                    .map(described -> described.getBytes(StandardCharsets.UTF_8));
            default -> files.read(name);
        };
    }

    @Override
    public Optional<OpenPages> pages() {
        return Optional.of(listening);
    }

    @Override
    public Optional<EditorsPages> editorsPages() {
        return editorsPages;
    }
}
