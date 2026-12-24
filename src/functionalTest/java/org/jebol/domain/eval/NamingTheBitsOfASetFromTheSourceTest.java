package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class NamingTheBitsOfASetFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    private static String errorFrom(String source) {
        return answerTo(String.format("""
                error: try [%s] reduce [error/id error/arg1]""", source));
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("a binary names each octet as a character, and in a block is octets of the set")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            equal? charset "Axy" append charset "xy" #{41}          | #(true)
            equal? charset "Axy" poke charset "xy" #{41} true       | #(true)
            equal? charset "y" remove/key charset "xy" #{78}        | #(true)
            append make bitset! [9] [#{41}]                         | #(bitset! #{4140})
            append make bitset! [9] [bits #{41}]                    | #(bitset! #{4140})
            remove/key make bitset! [9] [#{FF}]                     | #(bitset! #{FF40})
            poke make bitset! [9] [#{FF}] false                     | #(bitset! #{FF40})
            append complement make bitset! [9] [#{FF}]              | #(bitset! not #{FF40})
            """)
    void nameBitsWithBinary(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("NOT at the head of a block turns the set into a complemented one")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            append make bitset! [1] [not 2]                         | #(bitset! not #{60})
            append make bitset! [1] [not]                           | #(bitset! not #{40})
            remove/key make bitset! [1 2] [not 2]                   | #(bitset! not #{40})
            append complement make bitset! [1 2] [not 2]            | #(bitset! not #{40})
            b: make bitset! [1] b/([not 2]): true b                 | #(bitset! not #{60})
            """)
    void turnWithNot(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("a block refused partway keeps the bits named before what was refused")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            b: make bitset! 8 try [append b [1 x]] b                | #(bitset! #{40})
            b: make bitset! 8 try [append b [1 5 - 2]] b            | #(bitset! #{40})
            b: make bitset! 8 try [append b [1 - 3 6 - x]] b        | #(bitset! #{70})
            """)
    void keepWhatCameBefore(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | {1}")
    @DisplayName("what names no bits is refused")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            make bitset! [2147483648 #{10}]                         | [out-of-range 2147483648]
            make bitset! [[2147483648]]                             | [out-of-range 2147483648]
            make bitset! [2147483647]                               | [invalid-arg [2147483647]]
            make bitset! [1 - 268435456]                            | [invalid-arg [1 - 268435456]]
            make bitset! [1 '- 5]                                   | [invalid-arg [1 '- 5]]
            make bitset! [1 -: 5]                                   | [invalid-arg [1 -: 5]]
            make bitset! @abc                                       | [invalid-arg @abc]
            make bitset! quote (1 2)                                | [invalid-arg (1 2)]
            append make bitset! 8 [2147483648]                      | [out-of-range 2147483648]
            append make bitset! 8 [-1]                              | [out-of-range -1]
            append make bitset! 8 #a                                | [invalid-type #(issue!)]
            poke make bitset! 8 [2147483648] true                   | [out-of-range 2147483648]
            remove/key make bitset! 8 [2147483648]                  | [out-of-range 2147483648]
            remove/part make bitset! 8 [2147483648]                 | [out-of-range 2147483648]
            remove/part make bitset! 8 quote (1)                    | [invalid-arg (1)]
            """)
    void refuseWhatNamesNoBits(String source, String expected) {
        assertThat(errorFrom(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("a path writes whatever POKE does")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            b: charset "xy" b/("x"): false equal? b charset "y"     | #(true)
            b: charset "xy" b/("a"): 0 equal? b charset "axy"       | #(true)
            b: charset "xy" b/("x"): none equal? b charset "y"      | #(true)
            b: make bitset! 8 b/([1 - 3]): true b                   | #(bitset! #{70})
            b: make bitset! 8 b/3: true b                           | #(bitset! #{10})
            """)
    void writeThroughPath(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | {1}")
    @DisplayName("and refuses what POKE does, a locked set before anything else")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            b: make bitset! 8 b/x: true                             | [invalid-type #(word!)]
            b: make bitset! 8 b/(1.5): true                         | [invalid-type #(decimal!)]
            b: make bitset! 8 b/(none): true                        | [invalid-type #(none!)]
            b: make bitset! 8 b/(-1): true                          | [out-of-range -1]
            b: make bitset! 8 b/2147483648: true                    | [out-of-range 2147483648]
            b: protect make bitset! 8 b/x: true                     | [protected _]
            """)
    void refuseThroughPath(String source, String expected) {
        assertThat(errorFrom(source)).isEqualTo(expected);
    }

    @Test
    @DisplayName("a block naming no bits in a path is a path that cannot be set")
    void refuseBlockThroughPath() {
        assertThat(errorFrom("b: make bitset! 8 b/([1 x]): true"))
                .isEqualTo("[bad-path-set b/([1 x]):]");
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("FIND asks for all that a block names, and FIND/ANY for any of it")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            find charset "xy" [#{7879}]                             | #(true)
            find charset "xy" [#{787A}]                             | #(false)
            find charset "xy" ["" "z"]                              | #(false)
            find charset "xy" []                                    | #(true)
            find/any charset "xy" ["z" "x"]                         | #(true)
            find/any charset "xy" "zq"                              | #(false)
            find/any charset "xy" ["z" "q"]                         | #(true)
            find/any charset "xy" []                                | #(true)
            find/any charset "xy" [1 - 5]                           | #(true)
            find charset "xy" ["z" 1.5]                             | #(false)
            find make bitset! [70000] [70000]                       | #(true)
            find make bitset! [70000 - 70002] [70000 - 70002]       | #(true)
            find make bitset! [70000 - 70002] [70000 - 70003]       | #(false)
            """)
    void askAboutBlock(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | {1}")
    @DisplayName("and refuses what it cannot ask about")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            find charset "xy" [1.5]                                 | [invalid-type #(decimal!)]
            find charset "xy" [#{78} [1]]                           | [invalid-type #(block!)]
            find charset "xy" [@x]                                  | [invalid-type #(ref!)]
            find charset "xy" [#x]                                  | [invalid-type #(issue!)]
            find charset "xy" [not "z"]                             | [invalid-type #(word!)]
            find charset "xy" [#"x" - 1]                            | [invalid-arg 1]
            find charset "xy" [#"y" - #"x"]                         | [past-end #"x"]
            find charset "xy" [2147483648]                          | [out-of-range 2147483648]
            pick make bitset! 8 [5 - 1]                             | [past-end 1]
            pick make bitset! 8 [1 - 2147483648]                    | [out-of-range 2147483648]
            """)
    void refuseToAskAboutBlock(String source, String expected) {
        assertThat(errorFrom(source)).isEqualTo(expected);
    }

    @Test
    @Timeout(20)
    @DisplayName("a run of sixteen million bits is made at once")
    void makeLongRun() {
        assertThat(answerTo("length? make bitset! [1 - 16777215]")).isEqualTo("16777216");
        assertThat(answerTo("b: append make bitset! 8 [1 - 16777215] b/16777215")).isEqualTo("#(true)");
    }
}
