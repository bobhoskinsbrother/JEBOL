package dev.jebol.devtools.llm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AWordIsComparedWithRebolsTest {

    private final AgainstRebol rebol = new AgainstRebol();

    @Test
    @DisplayName("a function says whether Rebol has it, takes the same, or differs on purpose and how")
    void comparesAFunction() {
        assertThat(rebol.describeFunction("append")).contains("has it too", "takes the same");
        assertThat(rebol.describeFunction("Append")).isEqualTo(rebol.describeFunction("append"));
        assertThat(rebol.describeFunction("random")).contains("on purpose", "secure randomness");
        assertThat(rebol.describeFunction("size-class?")).contains("does not have it");
    }

    @Test
    @DisplayName("the list has every function a real Rebol was asked about, and each that does not take the same says why")
    void explainsEveryDifference() {
        List<String> differing = rebol.rebolsFunctions().stream().filter(line -> line.endsWith(" differs"))
                .map(line -> line.substring(0, line.indexOf(' '))).toList();

        assertThat(rebol.rebolsFunctions()).hasSizeGreaterThan(500).doesNotHaveDuplicates();
        assertThat(rebol.differences()).containsKeys(differing.toArray(String[]::new));
    }

    @Test
    @DisplayName("each difference is a whole sentence about one function")
    void writesEachDifferenceAsASentence() {
        assertThat(rebol.differences()).allSatisfy((name, sentence) -> {
            assertThat(name).doesNotContain(" ");
            assertThat(sentence).endsWith(".");
        });
    }
}
