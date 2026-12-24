package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class UnsetTakesOnlyPlainWordsFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("UNSET of a block unsets its words and leaves what is written as anything else alone")
    @CsvSource(delimiter = '|', textBlock = """
            unset 'no-such unset? get/any 'no-such                     | #(true)
            unset none                                                 | _
            unset []                                                   | #(unset)
            a: b: 5 unset [a b] reduce [unset? get/any 'a unset? get/any 'b] | [#(true) #(true)]
            a: b: 5 unset [a 5 b] unset? get/any 'b                    | #(true)
            a: b: 5 unset [a: b] unset? get/any 'b                     | #(true)
            a: b: 5 unset [a 'b] unset? get/any 'b                     | #(false)
            a: b: 5 unset [a :b] unset? get/any 'b                     | #(false)
            a: b: 5 unset [a "b" b] unset? get/any 'b                  | #(true)
            a: 5 unset [[a]] unset? get/any 'a                         | #(false)
            """)
    void leavesOtherWords(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("UNSET takes a word, and not one that is locked or unknown")
    @CsvSource(delimiter = '|', textBlock = """
            a: 5 unset quote :a                                        | [expect-arg unset]
            a: 5 unset quote /a                                        | [expect-arg unset]
            a: 5 unset quote a:                                        | [expect-arg unset]
            unset to word! "zzz"                                       | [not-defined zzz]
            kept: 5 protect 'kept unset 'kept                          | [locked-word kept]
            gone: kept-too: 5 protect 'kept-too unset [gone kept-too]  | [locked-word kept-too]
            """)
    void refuses(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
