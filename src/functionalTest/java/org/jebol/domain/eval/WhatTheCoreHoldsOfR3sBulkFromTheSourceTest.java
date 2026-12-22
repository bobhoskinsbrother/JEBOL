package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
        because = "it lists what the core holds alone, and the Android app carries the image codecs beside it")
class WhatTheCoreHoldsOfR3sBulkFromTheSourceTest {

    private static final String PROBE = "/org/jebol/what-a-build-holds.r3";
    private static final String ONLY_IN_BULK = "/org/jebol/what-only-r3-bulk-holds.tsv";
    private static final String STILL_IN_THE_CORE = "/org/jebol/what-of-bulk-is-still-in-the-core.tsv";
    private static final int ENTRIES_ONLY_BULK_HOLDS = 174;

    private static String read(String resource) throws IOException {
        try (InputStream stream = Objects.requireNonNull(
                WhatTheCoreHoldsOfR3sBulkFromTheSourceTest.class.getResourceAsStream(resource), resource)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Set<String> entriesIn(String text) {
        return text.lines().filter(line -> line.contains("\t")).collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> heldByTheCore() throws IOException {
        StringBuilder printed = new StringBuilder();
        Interpreter interpreter = AnInterpreter.createWithOutput(printed::append);
        String probe = read(PROBE);
        interpreter.defineNewWordsIn(probe);
        interpreter.run(probe);
        return entriesIn(printed.toString());
    }

    @Test
    @DisplayName("the probe reaches its end and finds what every build of R3 holds")
    void theProbeRunsToItsEnd() throws IOException {
        assertThat(heldByTheCore()).contains(
                "lib\tappend", "scheme\tfile", "codec\tzip", "module\tsmtp",
                "catalog/actions\tappend", "base\t64");
    }

    @Test
    @DisplayName("the transcript holds every entry a real Bulk build adds to a real Core build")
    void theTranscriptIsWhole() throws IOException {
        assertThat(entriesIn(read(ONLY_IN_BULK))).hasSize(ENTRIES_ONLY_BULK_HOLDS);
    }

    @Test
    @DisplayName("of what only R3's Bulk product holds, the core holds what is listed as still to move and nothing else")
    void theCoreHoldsOnlyWhatIsStillToMove() throws IOException {
        Set<String> bulkInTheCore = heldByTheCore();
        bulkInTheCore.retainAll(entriesIn(read(ONLY_IN_BULK)));

        assertThat(bulkInTheCore).containsExactlyInAnyOrderElementsOf(entriesIn(read(STILL_IN_THE_CORE)));
    }
}
