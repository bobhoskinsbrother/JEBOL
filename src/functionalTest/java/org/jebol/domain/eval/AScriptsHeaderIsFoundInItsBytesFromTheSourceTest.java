package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptsHeaderIsFoundInItsBytesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a header is found line by line, inside a block too, and after a mark")
    @CsvSource(delimiter = '|', textBlock = """
            find-script to binary! "[rebol []]"                        | #{5B7265626F6C205B5D5D}
            find-script to binary! "a^/[rebol []] 5"                   | #(binary! #{610A5B7265626F6C205B5D5D2035} 3)
            find-script to binary! "[^/rebol []]"                      | #{5B0A7265626F6C205B5D5D}
            find-script to binary! "[[rebol []]]"                      | #(binary! #{5B5B7265626F6C205B5D5D5D} 2)
            find-script to binary! "[ a rebol []]"                     | _
            find-script to binary! "rebol ;x^/[]"                      | #{7265626F6C203B780A5B5D}
            find-script to binary! "rebol a^/[]"                       | _
            find-script to binary! "rebol rebol []"                    | #(binary! #{7265626F6C207265626F6C205B5D} 7)
            find-script to binary! "a^Mrebol []"                       | #(binary! #{610D7265626F6C205B5D} 3)
            find-script to binary! "é^/rebol []"                      | #(binary! #{C3A90A7265626F6C205B5D} 4)
            find-script to binary! "a^@^/rebol []"                     | _
            find-script #{EFBBBF5245424F4C205B5D}                      | #(binary! #{EFBBBF5245424F4C205B5D} 4)
            find-script next #{00EFBBBF5245424F4C205B5D}               | #(binary! #{00EFBBBF5245424F4C205B5D} 5)
            find-script #{FFFE5245424F4C205B5D}                        | _
            find-script #{0000FEFF5245424F4C205B5D}                    | _
            find-script #{5245424F4C20FF5B5D}                          | #{5245424F4C20FF5B5D}
            find-script #{5245424F4C}                                  | _
            load to binary! "[rebol [title: {a}] 1 2] 3"               | [1 2]
            load to binary! "x^/[rebol [title: {a}] 1 2] 3"            | [1 2]
            second load/header to binary! "[rebol [title: {a}] 1 2] 3" | 1
            do to binary! "[rebol [title: {a}] 1 2] 3"                 | 2
            load #{EFBBBF7265626F6C205B5D2031}                         | 1
            """)
    void findsHeader(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
