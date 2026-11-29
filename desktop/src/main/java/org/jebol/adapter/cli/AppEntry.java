package org.jebol.adapter.cli;

import org.jebol.domain.read.Transcoder;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.Value;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

final class AppEntry {

    static final String DECLARATION = "app.reb";
    static final String DEFAULT_ENTRY = "main.reb";
    private static final String ENTRY_FIELD = "entry";

    private AppEntry() {
    }

    static Path find(Path app) {
        Path folder = app.toAbsolutePath().normalize();
        String named = declaredEntry(folder.resolve(DECLARATION)).orElse(DEFAULT_ENTRY);
        Path entry = folder.resolve(named).normalize();
        if (Path.of(named).isAbsolute() || !entry.startsWith(folder)) {
            throw new IllegalArgumentException(app + "'s " + DECLARATION + " names the entry " + named
                    + ", which is outside the app's directory");
        }
        if (!Files.isRegularFile(entry)) {
            throw new IllegalArgumentException(app + " is a directory, and an app is run from its entry, "
                    + named + ", which is not there");
        }
        return entry;
    }

    private static Optional<String> declaredEntry(Path declaration) {
        if (!Files.isRegularFile(declaration)) {
            return Optional.empty();
        }
        List<Value> fields = Transcoder.transcode(readText(declaration)).values()
                .map(AnyBlockValue::remaining)
                .orElse(List.of());
        for (int at = 0; at + 1 < fields.size(); at++) {
            if (fields.get(at) instanceof SetWordValue named
                    && named.canonical().equals(ENTRY_FIELD)
                    && fields.get(at + 1) instanceof FileValue file) {
                return Optional.of(file.form());
            }
        }
        return Optional.empty();
    }

    private static String readText(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
