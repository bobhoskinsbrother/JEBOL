package dev.jebol.devtools.llm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ALongListOfWordsNamesTheRestTest {

    private static List<ListedWord> wordsTo(int last) {
        return IntStream.rangeClosed(1, last).mapToObj(number -> new ListedWord("w" + number, "value " + number)).toList();
    }

    @Test
    @DisplayName("forty words are all shown with their values")
    void showsFortyWithTheirValues() {
        assertThat(ListedWord.describe(wordsTo(40)).lines()).hasSize(40).first().isEqualTo("  w1 = value 1");
        assertThat(ListedWord.describe(wordsTo(40))).endsWith("  w40 = value 40");
    }

    @Test
    @DisplayName("each word past the fortieth is named, with how to see its value")
    void namesTheRest() {
        assertThat(ListedWord.describe(wordsTo(43)).lines()).hasSize(41).endsWith(
                "  w40 = value 40",
                "  and 3 more, whose values look shows when given one as value: w41, w42, w43");
    }

    @Test
    @DisplayName("a long value is cut short, and no words are nothing")
    void cutsALongValue() {
        assertThat(ListedWord.describe(List.of(new ListedWord("text", "x".repeat(121)))))
                .isEqualTo("  text = " + "x".repeat(120) + "...");
        assertThat(ListedWord.describe(List.of())).isEmpty();
    }
}
