package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public record AiSettings(boolean isOn, Set<Ability> allowed) {

    public static final String FILE = ".jebol/ai.json";

    private static final String ON = "on";
    private static final String ALLOWED = "allowed";
    private static final String WHERE_IT_IS_TURNED_ON =
            ". A person turns it on in the dev tools' window, or with the dev tools' command ai --on";
    private static final AiSettings NOT_CHOSEN = new AiSettings(true, EnumSet.allOf(Ability.class));

    public static AiSettings readFrom(Path app) {
        Path file = app.resolve(FILE);
        if (!Files.isRegularFile(file)) {
            return NOT_CHOSEN;
        }
        try {
            Message kept = Message.read(Files.readString(file));
            return new AiSettings(kept.isSet(ON), kept.texts(ALLOWED).stream()
                    .flatMap(word -> Ability.named(word).stream())
                    .collect(Collectors.toCollection(() -> EnumSet.noneOf(Ability.class))));
        } catch (IOException | IllegalArgumentException unreadable) {
            throw new ToolFailed(file + " cannot be read, so nothing is allowed: " + unreadable.getMessage());
        }
    }

    public static boolean isChosenFor(Path app) {
        return Files.isRegularFile(app.resolve(FILE));
    }

    public static AiSettings turnedOffFor(Path app) {
        try {
            return new AiSettings(false, readFrom(app).allowed());
        } catch (ToolFailed unreadable) {
            return new AiSettings(false, EnumSet.allOf(Ability.class));
        }
    }

    public static String describeFor(Path app) {
        if (!isChosenFor(app)) {
            return "Nothing is chosen for this app. While the dev tools' service runs, an LLM may not work on it."
                    + " Otherwise one that you connect may use every tool. Choose with ai --on or ai --off.";
        }
        try {
            return readFrom(app).describe();
        } catch (ToolFailed unreadable) {
            return unreadable.getMessage();
        }
    }

    public void writeTo(Path app) {
        Path file = app.resolve(FILE);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, new IndentedJson().write(Message.empty().with(ON, isOn)
                    .with(ALLOWED, allowed.stream().sorted().map(Ability::word).toList())));
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    Optional<String> explainRefusal(Ability wanted) {
        if (!isOn) {
            return Optional.of("AI is turned off for this app" + WHERE_IT_IS_TURNED_ON);
        }
        return allowed.contains(wanted) ? Optional.empty()
                : Optional.of(wanted.describe() + " is turned off for this app" + WHERE_IT_IS_TURNED_ON);
    }

    private String describe() {
        if (!isOn) {
            return "AI is off for this app.";
        }
        return "AI is on for this app. The LLM's tools are on for: " + (allowed.isEmpty() ? "nothing"
                : allowed.stream().sorted().map(Ability::word).collect(Collectors.joining(", "))) + ".";
    }
}
