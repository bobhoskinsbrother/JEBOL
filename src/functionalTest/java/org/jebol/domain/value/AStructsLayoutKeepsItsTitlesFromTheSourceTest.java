package org.jebol.domain.value;

import org.jebol.application.AnInterpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AStructsLayoutKeepsItsTitlesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("SPEC-OF returns the titles, the leading block and the notes after fields")
    @CsvSource(delimiter = '|', textBlock = """
            mold/flat spec-of make struct! ["title" y [uint8!]]           | {["title" y [uint8!]]}
            mold/flat spec-of make struct! [["title"] y [uint8!]]         | {[["title"] y [uint8!]]}
            mold/flat spec-of make struct! [y [uint8!] "one" z [uint8!]]  | {[y [uint8!] "one" z [uint8!]]}
            mold/flat spec-of make struct! [y [struct! ["in" z [uint8!]]]] | {[y [struct! ["in" z [uint8!]]]]}
            """)
    void keepsTheTitles(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @Test
    @DisplayName("each field starts a line of the layout and a title does not")
    void fieldsStartLines() {
        assertThat(AnInterpreter.create().run("""
                mold/all make struct! ["title" y [uint8!] "note" z [uint8!]]""").value())
                .isEqualTo(StringValue.of("""
                        #(struct! ["title"
                        y [uint8!] "note"
                        z [uint8!]] [
                            y: 0
                            z: 0
                        ])"""));
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a struct written out reads back with its titles")
    @CsvSource(delimiter = '|', textBlock = """
            s: make struct! ["title" y [uint8!]] equal? spec-of s spec-of load mold/all s      | #(true)
            s: make struct! [[a] y [uint8!] "n"] equal? spec-of s spec-of load mold/all s      | #(true)
            """)
    void readsBack(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @Test
    @DisplayName("changing the block given to MAKE changes no struct")
    void copiesTheTitles() {
        assertThat(answerTo("""
                b: ["title" y [uint8!]] s: make struct! b append b/1 "x"
                reduce [b/1 == "titlex" "title" == first spec-of s]"""))
                .isEqualTo("[#(true) #(true)]");
    }
}
