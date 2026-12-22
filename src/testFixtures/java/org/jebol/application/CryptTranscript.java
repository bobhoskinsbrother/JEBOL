package org.jebol.application;

import org.jebol.domain.value.Lists;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

public final class CryptTranscript {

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
        Interpreter interpreter = AnInterpreter.createWithOutput(printed::append);
        interpreter.defineNewWordsIn(source);
        interpreter.run(source);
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
