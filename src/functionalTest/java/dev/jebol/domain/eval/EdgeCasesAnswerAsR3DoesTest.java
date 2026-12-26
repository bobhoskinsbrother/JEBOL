package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class EdgeCasesAnswerAsR3DoesTest {

    private static final String R3_ANSWERS = "/dev/jebol/edge-cases-as-r3-answers.tsv";

    private static final int EXPECTED_CASES = 16615;

    private record EdgeCase(String title, String source, String answer) {

        static EdgeCase read(String line) {
            String[] columns = line.split("\t", 3);
            return new EdgeCase(columns[0], columns[1], columns[2]);
        }

        boolean protectsWordsLaterCasesUse() {
            return source.contains("protect");
        }

        boolean endsLinesAsItsPlatformDoes() {
            return source.contains("enline");
        }
    }

    private static String answerTo(Interpreter interpreter, String source) {
        String asked = String.format("""
                molded: func [error field /local text] [
                    either error? try [text: mold/flat get in error field] ["<unmoldable>"] [text]
                ]
                edge-case: {%s}
                set/any 'r try [do edge-case]
                either error? :r [
                    ajoin [
                        r/type "/" r/id " " molded r 'arg1 " " molded r 'arg2 " " molded r 'arg3
                        " near " molded r 'near
                        " in " mold/flat either find r/where 'try [copy/part r/where find r/where 'try] [r/where]
                    ]
                ] [either unset? :r ["unset"] [mold/flat :r]]
                """, source.replace("^", "^^"));
        interpreter.defineNewWordsIn(asked);
        return Molder.form(interpreter.run(asked).value()).replaceAll("#\\(struct! \\d+", "#(struct! ID");
    }

    private Map<String, List<EdgeCase>> readR3Answers() throws Exception {
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream(R3_ANSWERS)),
                StandardCharsets.UTF_8))) {
            return lines.lines().map(EdgeCase::read)
                    .collect(Collectors.groupingBy(EdgeCase::title, LinkedHashMap::new, Collectors.toList()));
        }
    }

    @TestFactory
    @DisplayName("the edges of make, series, sorting and errors answer as r3 does")
    Stream<DynamicContainer> coverEdgeCases() throws Exception {
        Map<String, List<EdgeCase>> subjects = readR3Answers();
        assertThat(subjects.values().stream().mapToInt(List::size).sum()).isEqualTo(EXPECTED_CASES);
        return subjects.entrySet().stream().map(subject -> {
            Interpreter shared = AnInterpreter.create();
            return DynamicContainer.dynamicContainer(subject.getKey(), subject.getValue().stream()
                    .map(edge -> DynamicTest.dynamicTest(edge.source(),
                            () -> assertThat(answerTo(chooseInterpreter(edge, shared), edge.source()))
                                    .isEqualTo(edge.answer()))));
        });
    }

    private static Interpreter chooseInterpreter(EdgeCase edge, Interpreter shared) {
        if (edge.endsLinesAsItsPlatformDoes()) {
            return AnInterpreter.writingLocalFilesForPosix();
        }
        return edge.protectsWordsLaterCasesUse() ? AnInterpreter.create() : shared;
    }
}
