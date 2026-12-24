package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ACharacterIsWrittenIntoABinaryAsUtf8FromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a character past ASCII goes in as its UTF-8 bytes, over the character that starts there")
    @CsvSource(delimiter = '|', textBlock = """
            s: #{6162} s/1: #"é" s                                    | #{C3A962}
            s: #{6162} s/1: "漢" s                                    | #{E6BCA262}
            s: #{6162} s/1: next "a漢" s                              | #{E6BCA262}
            s: #{6162} s/2: #"é" s                                    | #{61C3A9}
            s: #{C3A961} s/1: #"x" s                                   | #{78A961}
            s: #{C3A961} s/1: #"é" s                                  | #{C3A961}
            s: #{C3A961} s/2: #"é" s                                  | #{C3C3A961}
            s: #{C3A961} s/1: #"漢" s                                 | #{E6BCA261}
            s: #{E6BCA261} s/1: #"é" s                                | #{C3A961}
            s: #{E6BCA261} s/2: #"é" s                                | #{E6C3A9A261}
            s: #{E6BCA261} s/1: "a" s                                  | #{61BCA261}
            s: #{FF6162} s/1: #"é" s                                  | #{C3A96162}
            s: #{61FF62} s/2: #"é" s                                  | #{61C3A962}
            s: #{F09F9880} s/1: #"é" s                                | #{C3A9}
            s: #{61} s/1: #"^(10FFFF)" s                               | #{F48FBFBF}
            s: #{6162} s/1: #"^(7F)" s                                 | #{7F62}
            s: #{6162} s/1: #"^(80)" s                                 | #{C28062}
            s: #{6162} s/1: 128 s                                      | #{8062}
            s: next #{616263} s/2: "é" head s                         | #{6162C3A9}
            o: object [s: #{6162}] o/s/1: "é" o/s                     | #{C3A962}
            s: #{6162} poke s 1 #"é" s                                | #{E962}
            s: #{6162} poke s 1 65 s                                   | #{4162}
            """)
    void writesTheBytesOfTheCharacter(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a binary has a length, a size and the width its text takes on a terminal")
    @CsvSource(delimiter = '|', textBlock = """
            s: #{C3A9} s/length                                        | 2
            s: next #{616263} s/length                                 | 2
            s: next #{616263} s/size                                   | 2
            s: next #{616263} s/width                                  | 2
            s: tail #{6162} s/width                                    | 0
            s: #{C3A9} s/width                                         | 1
            s: #{E6BCA261} s/width                                     | 3
            s: #{F09F9880} s/width                                     | 2
            s: #{61CC81} s/width                                       | 1
            s: #{8080} s/width                                         | 2
            s: #{FFFFFF61} s/width                                     | 4
            s: #{E6BC61} s/width                                       | 1
            s: #{09} s/width                                           | 0
            """)
    void tellsLengthSizeAndWidth(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("what is no octet is refused by name")
    @CsvSource(delimiter = '|', textBlock = """
            poke #{6162} 1 "z"                                         | [invalid-arg "z"]
            poke #{6162} 1 1.5                                         | [invalid-arg 1.5]
            poke #{6162} 1 none                                        | [invalid-arg _]
            poke #{6162} 1 #{41}                                       | [invalid-arg #{41}]
            poke #{6162} 1 [1]                                         | [invalid-arg [1]]
            poke #{6162} 1 -1                                          | [invalid-arg -1]
            poke #{6162} 1 1114112                                     | [invalid-arg 1114112]
            poke #{6162} 1 9223372036854775807                         | [invalid-arg 9223372036854775807]
            poke #{6162} 1 256                                         | [out-of-range 256]
            poke #{6162} 1 1114111                                     | [out-of-range 1114111]
            poke #{6162} 1 #"漢"                                      | [out-of-range #"漢"]
            poke #{6162} 9 1                                           | [out-of-range 9]
            poke #{6162} 9 "z"                                         | [out-of-range 9]
            s: #{6162} s/3: #"é"                                      | [out-of-range 3]
            s: #{61} s/length: 3                                       | [bad-path-set s/length:]
            s: #{61} s/user                                            | [invalid-path s/user]
            """)
    void refusesWhatIsNoOctet(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
