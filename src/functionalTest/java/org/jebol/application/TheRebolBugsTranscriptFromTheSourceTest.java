package org.jebol.application;

import org.jebol.domain.value.Lists;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.jebol.application.RebolBugsTranscript.SEPARATOR;
import static org.jebol.testing.OnEachTarget.elsewhere;
import static org.jebol.testing.OnEachTarget.expected;
import static org.jebol.testing.OnEachTarget.on;

@ExtendWith(LetsGoOfHeldFiles.class)
class TheRebolBugsTranscriptFromTheSourceTest {

    private static final Set<String> NOT_PATCHED_IN_THE_FIXED_BUILD = Set.of("clipboard open twice");

    private static final Map<String, String> ANSWERED_OTHERWISE_BY_R3_ON_WINDOWS = Map.of(
            "file rename by name of open", "[error no-rename %named.txt]");

    private static final Map<String, String> DELIBERATE = Map.ofEntries(
            entry("find 128", "#{80}"),
            entry("find 200", "#{C8}"),
            entry("find 254", "#{FE}"),
            entry("find 255", "#{FF}"),
            entry("find/case 255", "#{FF}"),
            entry("find/tail 255", "#{01}"),
            entry("find/match 255", "#{FF00}"),
            entry("find/last 255", "#{FF00}"),
            entry("find/reverse 255", "#{FF00}"),
            entry("find/skip 255", "#{FF00}"),
            entry("find/part 255 inside", "#{FF}"),
            entry("select 254", "1"),
            entry("select 255", "1"),
            entry("image block of two tuples", "[image 2x1 #{010203040506} #{FFFF}]"),
            entry("image block of four-tuples", "[image 2x1 #{010203040506} #{FF00}]"),
            entry("image block too short", "[image 2x1 #{010203FFFFFF} #{FFFF}]"),
            entry("image block too long", "[image 2x1 #{010203040506} #{FFFF}]"),
            entry("image block empty", "[image 2x1 #{FFFFFFFFFFFF} #{FFFF}]"),
            entry("image block not tuples", "[error invalid-arg x]"),
            entry("image zero size block", "[image 0x0 #{} #{}]"),
            entry("image block from its index", "[image 2x1 #{040506070809} #{FFFF}]"),
            entry("image block integer", "[error invalid-arg 7]"),
            entry("clipboard open twice", "[error already-open clipboard://]"),
            entry("detab offset", molded("b   c")),
            entry("detab offset past length", molded("ef  g")),
            entry("detab offset binary", "#{2020202062}"),
            entry("entab spaces alone", molded("^-  ")),
            entry("entab trailing spaces", molded("  ")),
            entry("entab trailing after newline", molded("a^/  ")),
            entry("entab offset", molded("^-x")),
            entry("entab offset binary", "#{0978}"));

    private static String molded(String text) {
        return '"' + text + '"';
    }

    private static Map<String, String> rebol;
    private static Map<String, String> rebolFixed;
    private static Map<String, String> jebol;

    @BeforeAll
    static void runTheProbes(@TempDir Path root) throws IOException {
        rebol = RebolBugsTranscript.recordedOnRebol();
        rebolFixed = RebolBugsTranscript.recordedOnFixedRebol();
        jebol = RebolBugsTranscript.printedHere(root);
    }

    @Test
    @DisplayName("JEBOL answers every probe the transcript holds, and nothing else")
    void answersEveryProbe() {
        assertThat(rebol).hasSize(196);
        assertThat(jebol.keySet()).containsExactlyElementsOf(rebol.keySet());
    }

    @Test
    @DisplayName("every probe that is not a deliberate difference answers what a real 3.22.5 answers on this system")
    void agreesWithRebolOutsideTheDeliberateLines() {
        Map<String, String> answeredOtherwiseByR3 = expected(
                on(TestTarget.DESKTOP_WINDOWS, ANSWERED_OTHERWISE_BY_R3_ON_WINDOWS),
                elsewhere(Map.of()));
        List<String> disagreeing = rebol.keySet().stream()
                .filter(label -> !DELIBERATE.containsKey(label))
                .filter(label -> !RebolBugsTranscript.needsCiphersPart(label))
                .filter(label -> !answeredOtherwiseByR3.getOrDefault(label, rebol.get(label)).equals(jebol.get(label)))
                .map(label -> label + SEPARATOR + "R3 " + answeredOtherwiseByR3.getOrDefault(label, rebol.get(label))
                        + SEPARATOR + "JEBOL " + jebol.get(label)).collect(Lists.snapshot());
        assertThat(disagreeing).isEmpty();
    }

    @Test
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
            because = "it asks what the core refuses alone, and the Android app carries the Bulk ciphers beside it")
    @DisplayName("the nineteen probes of a cipher the core leaves out are refused, as R3's Core product refuses them")
    void refusesTheCiphersTheCoreLeavesOut() {
        List<String> refused = rebol.keySet().stream()
                .filter(RebolBugsTranscript::needsCiphersPart)
                .filter(label -> jebol.get(label).startsWith("[error invalid-spec ")).collect(Lists.snapshot());
        assertThat(refused).hasSize(19);
    }

    @Test
    @DisplayName("each probe R3 answers otherwise on Windows names a probe in the transcript, recorded on Linux")
    void namesWindowsProbesThatExist() {
        assertThat(rebol.keySet()).containsAll(ANSWERED_OTHERWISE_BY_R3_ON_WINDOWS.keySet());
    }

    @Test
    @DisplayName("every deliberate line names a probe in the transcript")
    void namesProbesThatExist() {
        assertThat(rebol.keySet()).containsAll(DELIBERATE.keySet());
    }

    @Test
    @DisplayName("every deliberate line answers otherwise than a real 3.22.5 does")
    void differsFromRebolOnTheDeliberateLines() {
        DELIBERATE.forEach((label, answer) ->
                assertThat(answer).as(label).isNotEqualTo(rebol.get(label)));
    }

    @Test
    @DisplayName("JEBOL answers each deliberate line as written here")
    void answersTheDeliberateLinesAsWritten() {
        DELIBERATE.forEach((label, answer) ->
                assertThat(jebol.get(label)).as(label).isEqualTo(answer));
    }

    @Test
    @DisplayName("an R3 built with fixes.patch answers each patched deliberate line the same way")
    void agreesWithTheFixedBuild() {
        assertThat(rebolFixed.keySet()).containsExactlyElementsOf(rebol.keySet());
        DELIBERATE.forEach((label, answer) -> {
            if (!NOT_PATCHED_IN_THE_FIXED_BUILD.contains(label)) {
                assertThat(rebolFixed.get(label)).as(label).isEqualTo(answer);
            }
        });
    }

    @Test
    @DisplayName("the fixed build differs from a real 3.22.5 only on the deliberate lines")
    void fixedBuildDiffersOnlyOnTheDeliberateLines() {
        List<String> differing = rebol.keySet().stream()
                .filter(label -> !rebol.get(label).equals(rebolFixed.get(label))).collect(Lists.snapshot());
        assertThat(DELIBERATE.keySet()).containsAll(differing);
    }
}
