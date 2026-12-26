package dev.jebol.suite;

import dev.jebol.application.InterpreterForManyCases;
import dev.jebol.domain.value.Lists;
import org.junit.jupiter.api.DynamicTest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

public enum RefusalsRecordedFromR3 {

    ERROR_ARGUMENTS("/dev/jebol/error-arguments-as-r3-answers.tsv", """
            e: try [%s]
            either error? :e [
                molded: func [field /local m] [
                    m: try [mold/flat get/any in e field]
                    either error? m [
                        either all [m/id = 'expect-arg m/arg3 = end!] ["#(end)"] ["<unmoldable>"]
                    ] [m]
                ]
                print e/id
                print molded 'arg1
                print molded 'arg2
                print molded 'arg3
            ] [
                print "no-error"
                print ""
                print ""
                print ""
            ]
            """),

    NEAR_AND_WHERE("/dev/jebol/near-and-where-as-r3-answers.tsv", """
            e: try [%s]
            w: either all [block? e/where p: find e/where 'try] [copy/part e/where next p] [e/where]
            print e/id
            print mold/flat e/near
            print mold/flat w
            """);

    public record Refusal(String source, List<String> answer) {
    }

    private final String recorded;
    private final String probe;

    RefusalsRecordedFromR3(String recorded, String probe) {
        this.recorded = recorded;
        this.probe = probe;
    }

    public List<Refusal> all() {
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(RefusalsRecordedFromR3.class.getResourceAsStream(recorded)),
                StandardCharsets.UTF_8))) {
            return lines.lines()
                    .map(line -> line.split("\t", -1))
                    .map(row -> new Refusal(row[0], List.copyOf(Arrays.asList(row).subList(1, row.length))))
                    .collect(Lists.snapshot());
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    public List<Refusal> thoseTheCoreAnswers() {
        return all().stream()
                .filter(refusal -> !WordsOfOptionalParts.leftOutOfTheCore()
                        .contains(WordsOfOptionalParts.wordCalledIn(refusal.source())))
                .collect(Lists.snapshot());
    }

    public List<Refusal> thoseAnsweredFrom(String packageName) {
        return all().stream()
                .filter(refusal -> WordsOfOptionalParts.nativesBroughtFrom(packageName)
                        .contains(WordsOfOptionalParts.wordCalledIn(refusal.source())))
                .collect(Lists.snapshot());
    }

    public Stream<DynamicTest> judgeEach(List<Refusal> refusals) {
        StringBuilder printed = new StringBuilder();
        InterpreterForManyCases cases = new InterpreterForManyCases(printed::append);
        return refusals.stream().map(refusal -> DynamicTest.dynamicTest(refusal.source(), () -> {
            printed.setLength(0);
            cases.display(String.format(probe, refusal.source()));
            assertThat(printed.toString()).isEqualTo(String.join("\n", refusal.answer()) + "\n");
        }));
    }
}
