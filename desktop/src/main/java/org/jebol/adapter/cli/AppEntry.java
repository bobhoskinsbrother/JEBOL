package org.jebol.adapter.cli;

import org.jebol.domain.host.DeclaredApp;
import org.jebol.domain.read.Transcoder;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.TupleValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public final class AppEntry {

    public static final String DECLARATION = "app.reb";

    static final String DEFAULT_ENTRY = "main.reb";
    private static final String ENTRY_FIELD = "entry";
    private static final String IDENTITY_FIELD = "id";
    private static final String COLOUR_FIELD = "colour";
    private static final String LOOK_FIELD = "look";

    private AppEntry() {
    }

    public static String named(Path app) {
        return declaredEntry(app.resolve(DECLARATION)).orElse(DEFAULT_ENTRY);
    }

    public static Optional<String> identity(Path app) {
        return field(app.resolve(DECLARATION), IDENTITY_FIELD)
                .map(identity -> identity instanceof WordValue word ? word.spelling() : null);
    }

    public static Path find(Path app) {
        Path folder = app.toAbsolutePath().normalize();
        String named = named(folder);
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

    static DeclaredApp declaredApp(Path app) {
        Path declaration = app.toAbsolutePath().normalize().resolve(DECLARATION);
        return DeclaredApp.fromWritten(
                field(declaration, COLOUR_FIELD).filter(TupleValue.class::isInstance).map(Value::toString).orElse(null),
                field(declaration, LOOK_FIELD).map(look -> look instanceof WordValue word ? word.form() : null)
                        .orElse(null));
    }

    private static Optional<String> declaredEntry(Path declaration) {
        return field(declaration, ENTRY_FIELD).map(entry -> entry instanceof FileValue file ? file.form() : null);
    }

    private static Optional<Value> field(Path declaration, String name) {
        if (!Files.isRegularFile(declaration)) {
            return Optional.empty();
        }
        List<Value> fields = Transcoder.transcode(readText(declaration)).values()
                .map(AnyBlockValue::remaining)
                .orElse(List.of());
        for (int at = 0; at + 1 < fields.size(); at++) {
            if (fields.get(at) instanceof SetWordValue named && named.canonical().equals(name)) {
                return Optional.of(fields.get(at + 1));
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
