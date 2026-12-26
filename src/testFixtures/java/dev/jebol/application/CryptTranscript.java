package dev.jebol.application;

import dev.jebol.domain.value.Lists;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;

public final class CryptTranscript {

    private static final Duration LONG_ENOUGH_ON_ANY_MACHINE = Duration.ofSeconds(60);

    private CryptTranscript() {
    }

    public static List<String> recordedOnRebolsCore(String script) {
        return splitLines(readFixture(script + ".core.txt"));
    }

    public static List<String> recordedOnRebolsBulk(String script) {
        return splitLines(readFixture(script + ".bulk.txt"));
    }

    public static List<String> printedHere(String script) {
        String source = readFixture(script + ".r3");
        StringBuilder printed = new StringBuilder();
        Interpreter interpreter = AnInterpreter.createWithOutput(printed::append,
                Bounds.standard().withTimeLimit(LONG_ENOUGH_ON_ANY_MACHINE));
        interpreter.defineNewWordsIn(source);
        ScriptOutcome outcome = interpreter.run(source);
        if (!outcome.succeeded()) {
            throw new IllegalStateException(script + " stopped before its end: " + outcome.display());
        }
        return splitLines(printed.toString());
    }

    private static List<String> splitLines(String text) {
        return text.lines().collect(Lists.snapshot());
    }

    private static String readFixture(String name) {
        try {
            return new String(Files.readAllBytes(CarriedFixtures.file("crypt/" + name)), StandardCharsets.UTF_8);
        } catch (IOException cannotRead) {
            throw new UncheckedIOException(cannotRead);
        }
    }
}
