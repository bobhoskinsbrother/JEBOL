package org.jebol.suite;

import org.jebol.domain.eval.OptionalNativesFound;
import org.jebol.domain.value.DefaultNative;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

public final class WordsOfOptionalParts {

    private static final String LIBRARY_WORD = "lib\t";

    private static final Set<String> LEFT_OUT_OF_THE_CORE = listLeftOutOfTheCore();

    private WordsOfOptionalParts() {
    }

    public static Set<String> leftOutOfTheCore() {
        return LEFT_OUT_OF_THE_CORE;
    }

    public static Set<String> nativesThisBuildsPartsBring() {
        return OptionalNativesFound.found().stream()
                .flatMap(part -> part.make().stream())
                .map(DefaultNative::nativeName)
                .collect(Collectors.toUnmodifiableSet());
    }

    public static String wordCalledIn(String source) {
        return source.split("[ /]", 2)[0];
    }

    private static Set<String> listLeftOutOfTheCore() {
        Set<String> stillInTheCore = readLibraryWords("/org/jebol/what-of-bulk-is-still-in-the-core.tsv");
        return readLibraryWords("/org/jebol/what-only-r3-bulk-holds.tsv").stream()
                .filter(word -> !stillInTheCore.contains(word))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static Set<String> readLibraryWords(String resource) {
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(WordsOfOptionalParts.class.getResourceAsStream(resource)),
                StandardCharsets.UTF_8))) {
            return lines.lines()
                    .filter(line -> line.startsWith(LIBRARY_WORD))
                    .map(line -> line.substring(LIBRARY_WORD.length()))
                    .collect(Collectors.toUnmodifiableSet());
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
