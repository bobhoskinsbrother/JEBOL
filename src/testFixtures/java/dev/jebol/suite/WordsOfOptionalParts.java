package dev.jebol.suite;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.OptionalNativesFound;
import dev.jebol.domain.value.DefaultNative;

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

    private static final Set<String> LEFT_OUT_OF_THE_CORE =
            readLibraryWords("/dev/jebol/what-only-r3-bulk-holds.tsv");

    private WordsOfOptionalParts() {
    }

    public static Set<String> leftOutOfTheCore() {
        return LEFT_OUT_OF_THE_CORE;
    }

    public static Set<String> nativesBroughtFrom(String packageName) {
        return OptionalNativesFound.found().stream()
                .filter(part -> part.getClass().getPackageName().equals(packageName))
                .flatMap(part -> part.make(new GrantedServices()).stream())
                .map(DefaultNative::nativeName)
                .collect(Collectors.toUnmodifiableSet());
    }

    public static String wordCalledIn(String source) {
        return source.split("[ /]", 2)[0];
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
