package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class HalfAnEmailIsWrittenIntoTheWholeOfItFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a user or host is replaced in the whole address, wherever it stands")
    @CsvSource(delimiter = '|', textBlock = """
            e: to email! "a@b.c" e/user: "xyz.long" e                  | xyz.long@b.c
            e: to email! "a@b.c" e/user: "" e                          | #(email! "@b.c")
            e: to email! "a@b.c" e/user: 12 e                          | 12@b.c
            e: to email! "a@b.c" e/user: next "xy" e                   | y@b.c
            e: to email! "a@b.c" e/host: "xyz.long" e                  | a@xyz.long
            e: to email! "a@b.c" e/host: 12 e                          | a@12
            e: to email! "a@b@c" e/user                                | "a"
            e: to email! "a@b@c" e/host                                | "b@c"
            e: to email! "a@b@c" e/host: "z" e                         | a@z
            e: to email! "a@b.c" e/user: [a [b "c"] 1] e               | #(email! "ab c1@b.c")
            e: to email! "a@b.c" e/user: [1 2 #"x" <t> %f] e           | 12x<t>f@b.c
            e: to email! "a@b.c" e/host: next [a b c] e                | a@bc
            e: to email! "a@b.c" e/user: [] e                          | #(email! "@b.c")
            e: to email! "a@b.c" e/user: first [(a b)] e               | #(email! "a b@b.c")
            e: to email! "a@b.c" e/user: next #{4142} e                | 42@b.c
            e: at to email! "a@b.c" 4 e/user: "zz" index? e            | 4
            e: at to email! "a@b.c" 4 e/user: "zz" head e              | zz@b.c
            e: at to email! "a@b.c" 4 e/host: "zz" reduce [index? e head e] | [4 a@zz]
            """)
    void writesOneHalf(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
