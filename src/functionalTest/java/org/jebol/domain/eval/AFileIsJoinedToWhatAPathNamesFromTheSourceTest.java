package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AFileIsJoinedToWhatAPathNamesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("the text a person would read of the segment is joined with a slash")
    @CsvSource(delimiter = '|', textBlock = """
            f: %a f/(#"b")                                             | %a/b
            f: %a f/(<t>)                                              | %a/t
            f: %a f/(1.5)                                              | %a/1.5
            f: %a f/(1x2)                                              | %a/1x2
            f: %a f/([1 2])                                            | %a/1%202
            f: %a f/([1 "b" c])                                        | %a/1%20b%20c
            f: %a f/(none)                                             | %a/none
            f: %a f/(true)                                             | %a/true
            f: %a f/("b")                                              | %a/b
            f: %a f/("/b")                                             | %a/b
            f: %a f/("\\b")                                             | %a/b
            f: %a f/(%/b)                                              | %a/b
            f: %a f/('b)                                               | %a/b
            f: %a f/(#b)                                               | %a/b
            f: %a f/(@b)                                               | %a/b
            f: %a f/(#{6162})                                          | %a/6162
            f: %a f/(quote b:)                                         | %a/b
            f: %a f/(charset "a")                                      | %a/#%28bitset!%20#%7B00000000000000000000000040%7D%29
            f: %a f/(5%)                                               | %a/5%25
            f: %a f/($5)                                               | %a/$5
            f: %a f/(1.2.3)                                            | %a/1.2.3
            f: %a f/(5:00)                                             | %a/5%3A00
            f: %a f/(1-Jan-2020)                                       | %a/1-Jan-2020
            f: %a f/(integer!)                                         | %a/integer!
            f: %a f/(make object! [a: 1])                              | %a/a%3A%201
            f: %a f/('b/c)                                             | %a/b/c
            f: %a f/("")                                               | %a/
            f: %a f/(%b/)                                              | %a/b/
            f: %a f/1                                                  | %a/1
            f: %a f/-1                                                 | %a/-1
            f: %a f/(as url! "b")                                      | %a/b
            f: http://a.b f/("c d")                                    | #(url! "http://a.b/c d")
            f: http://a.b f/(#"c")                                     | http://a.b/c
            f: http://a.b f/([1 2])                                    | #(url! "http://a.b/1 2")
            f: http://a.b f/1                                          | http://a.b/1
            f: %a f/(())                                               | %a/
            f: %a f/(first [:b])                                       | %a/b
            f: %a f/(first ['b])                                       | %a/b
            f: %a f/(first [b:])                                       | %a/b
            f: %a f/(/b)                                               | %a/b
            f: %a f/("a^/b")                                           | %a/a%0Ab
            f: %a f/(["a^/b"])                                         | %a/a%0Ab
            f: %a f/(#"^/")                                            | %a/%0A
            f: %a f/(as tag! "b")                                      | %a/b
            f: %a f/(charset "ab")                                     | %a/#%28bitset!%20#%7B00000000000000000000000060%7D%29
            f: %a f/(#(int8! [1 2]))                                   | %a/1%202
            f: %a f/(#[a 1])                                           | %a/a%3A%201
            f: %a f/(first [(1 2)])                                    | %a/1%202
            f: %a f/(first [a/b])                                      | %a/a/b
            f: %a f/(first [:a/b])                                     | %a/a/b
            f: %a f/(a@b.c)                                            | %a/a@b.c
            f: %a f/(make gob! [])                                     | %a/make%20gob!%20%5Boffset%3A%200x0%20size%3A%20100x100%5D
            f: %a f/(#(typeset! [integer! block!]))                    | %a/integer!%20block!
            f: %"" f/b                                                 | %/b
            f: %a/ f/b                                                 | %a/b
            f: %a/ f/("")                                              | %a/
            f: next %abc f/b                                           | %bc/b
            f: %a f/(next "/b")                                        | %a/b
            f: %a f/(next "bc")                                        | %a/c
            f: %a f/b/c                                                | %a/b/c
            f: %a f/b/(1 + 1)/c                                        | %a/b/2/c
            f: http://a.b f/b                                          | http://a.b/b
            f: %a f/(true)                                             | %a/true
            """)
    void joinsText(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
