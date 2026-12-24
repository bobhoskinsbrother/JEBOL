package org.jebol.suite;

import org.jebol.application.AnInterpreter;
import org.jebol.application.CarriedFixtures;
import org.jebol.application.Interpreter;
import org.jebol.application.TextFiles;
import org.jebol.domain.read.TranscodeResult;
import org.jebol.domain.value.Lists;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class SuiteCoverageTest {

    private static final Path SUITE = CarriedFixtures.directory("rebol-suite");

    private static List<Coverage> coverage;

    @BeforeAll
    static void readSuiteOnce() {
        coverage = readCoverage(AnInterpreter.create());
    }

    private record Coverage(String file, int assertionsInSource, int assertionsRead, String note) {

        int missed() {
            return assertionsInSource - assertionsRead;
        }
    }

    private static List<Coverage> readCoverage(Interpreter reader) {
        List<Coverage> found = new ArrayList<>();
        try (Stream<Path> files = Files.list(SUITE)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".r3"))
                    .sorted(Comparator.comparing(Path::toString)).collect(Lists.snapshot())) {
                String source = TextFiles.read(path, StandardCharsets.UTF_8);
                long written = countTheAssertionsWrittenIn(source);
                found.add(coverageOf(reader, path, (int) written, source));
            }
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        return found;
    }

    private static long countTheAssertionsWrittenIn(String source) {
        var assertions = Pattern.compile("--assert(?![A-Za-z0-9?!*+<>=~-])")
                .matcher(stripCommentsAndStrings(source));
        long count = 0;
        while (assertions.find()) {
            count++;
        }
        return count;
    }

    private static String stripCommentsAndStrings(String source) {
        StringBuilder kept = new StringBuilder(source.length());
        boolean inQuotes = false;
        int braces = 0;
        boolean commented = false;
        for (int at = 0; at < source.length(); at++) {
            char letter = source.charAt(at);
            if (letter == '\n') {
                commented = false;
                kept.append(letter);
                continue;
            }
            if (commented) {
                continue;
            }
            if (!inQuotes && braces == 0 && letter == ';') {
                commented = true;
                continue;
            }
            if (letter == '^' && at + 1 < source.length()) {
                at++;
                continue;
            }
            boolean wasInside = inQuotes || braces > 0;
            if (braces == 0 && letter == '"') {
                inQuotes = !inQuotes;
            } else if (!inQuotes && letter == '{') {
                braces++;
            } else if (!inQuotes && letter == '}' && braces > 0) {
                braces--;
            } else if (!wasInside) {
                kept.append(letter);
            }
        }
        return kept.toString();
    }

    private static Coverage coverageOf(Interpreter reader, Path path, int written, String source) {
        String name = path.getFileName().toString();
        try {
            TranscodeResult loaded = reader.read(source);
            String note = loaded.succeeded() ? "read" : findTheFirstLineThatWillNotRead(reader, source);
            return new Coverage(name, written, SuiteFile.read(path).assertions().size(), note);
        } catch (RuntimeException thrown) {
            return new Coverage(name, written, 0,
                    "the reader threw " + thrown.getClass().getSimpleName()
                            + " instead of answering an error: " + thrown.getMessage());
        }
    }

    private static String findTheFirstLineThatWillNotRead(Interpreter reader, String source) {
        List<String> lines = source.lines().collect(Lists.snapshot());
        int lastGood = 0;
        for (int upTo = 1; upTo <= lines.size(); upTo++) {
            String prefix = String.join("\n", lines.subList(0, upTo));
            if (reader.read(prefix).succeeded()) {
                lastGood = upTo;
            }
        }
        if (lastGood >= lines.size()) {
            return "reads in prefixes but not whole";
        }
        String offending = lines.get(lastGood).strip();
        return "line " + (lastGood + 1) + ": "
                + offending.substring(0, Math.min(62, offending.length()));
    }

    @Test
    @DisplayName("every suite file is read to the end")
    void readsEveryFileToTheEnd() {
        List<String> short_ = coverage.stream()
                .filter(entry -> !entry.note().startsWith("read"))
                .map(entry -> String.format("  %-26s reaches %4d of %4d   %s", entry.file(), entry.assertionsRead(), entry.assertionsInSource(), entry.note())).collect(Lists.snapshot());

        assertThat(short_)
                .as("a suite file that is not read to the end. There is no list to "
                        + "add it to and no count that makes it acceptable: every "
                        + "assertion past the stop is invisible, a run that does not "
                        + "count them reports a green it has not earned, and two "
                        + "weeks went into chasing errors that were sitting behind "
                        + "exactly this. Read the file or take it out of the suite "
                        + "and say so in not-vendored.txt.%n%s",
                        String.join("\n", short_))
                .isEmpty();
    }

    @Test
    @DisplayName("every assertion a file writes is one the harness runs")
    void runsEveryAssertionWritten() {
        List<String> lost = coverage.stream()
                .filter(entry -> entry.missed() > 0)
                .map(entry -> String.format("  %-26s reaches %4d of %4d", entry.file(), entry.assertionsRead(), entry.assertionsInSource())).collect(Lists.snapshot());

        assertThat(lost)
                .as("an assertion written in a suite file that the harness does not "
                        + "run. There is no list to add it to. It was 907 over 37 "
                        + "files when only top-level assertions were sliced, and an "
                        + "assertion nobody runs is one nobody can be told about:%n%s",
                        String.join("\n", lost))
                .isEmpty();
    }

    @Test
    @DisplayName("what the reader still cannot take in, as a countable backlog")
    void recordsTheRemainingBacklog() {
        int written = coverage.stream().mapToInt(Coverage::assertionsInSource).sum();
        int read = coverage.stream().mapToInt(Coverage::assertionsRead).sum();
        List<Coverage> incomplete = coverage.stream()
                .filter(entry -> entry.missed() > 0).collect(Lists.snapshot());

        System.out.printf("%nreader reaches %d of %d assertions (%d%%)%n",
                read, written, written == 0 ? 100 : read * 100 / written);
        incomplete.forEach(entry -> System.out.printf("  %-24s %4d of %4d  (%s)%n",
                entry.file(), entry.assertionsRead(), entry.assertionsInSource(),
                entry.note()));

        assertThat(read).as("the reader reaches nothing at all").isPositive();
    }
}
