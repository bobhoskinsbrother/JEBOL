package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class LettersAreAlikeByOneTableFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A character on its own or in a text is known by its small letter, and one in a block by its capital")
    @CsvSource(delimiter = '|', textBlock = """
            #"σ" = #"ς"                                              | #(true)
            #"Σ" = #"ς"                                              | #(true)
            #"ſ" = #"s"                                               | #(true)
            #"İ" = #"i"                                               | #(false)
            #"µ" = #"μ"                                              | #(true)
            find [#"Σ"] #"ς"                                         | _
            find "Σ" #"ς"                                            | "Σ"
            select [#"Σ" 1] #"ς"                                     | _
            m: make map! [#"Σ" 1] m/(#"ς")                           | _
            [#"Σ"] = [#"ς"]                                          | #(false)
            [#"µ"] = [#"μ"]                                          | #(true)
            switch #"Σ" [#"ς" [1]]                                   | _
            unique [#"Σ" #"ς"]                                       | [#"Σ" #"ς"]
            unique "Σς"                                              | "Σ"
            intersect "Σ" "ς"                                        | "Σ"
            parse "Σ" [#"ς"]                                         | #(false)
            parse "Σ" [thru #"ς"]                                    | #(true)
            parse "Σ" [thru [#"ς"]]                                  | #(false)
            parse "Σa" ["ςa"]                                        | #(true)
            parse "Σa" [thru ["ςa"]]                                 | #(false)
            find "xİy" "i"                                            | _
            sort "a_B"                                                 | "_aB"
            sort [#"a" #"_" #"B"]                                      | [#"a" #"B" #"_"]
            sort/case "a_B"                                            | "B_a"
            replace/all "xΣy" "ς" "."                                | "x.y"
            """)
    void comparesLetters(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A word is known by its small letters, but for one of another size and a first letter that begins with another byte")
    @CsvSource(delimiter = '|', textBlock = """
            equal? 'É 'é                                             | #(true)
            equal? 'П 'п                                             | #(true)
            equal? 'aΩ 'aω                                           | #(true)
            equal? 'аР 'ар                                         | #(true)
            equal? 'Ω 'ω                                             | #(false)
            equal? 'Ра 'ра                                         | #(false)
            equal? 'aĿ 'aŀ                                           | #(true)
            equal? 'Ŀ 'ŀ                                             | #(false)
            find [Р] 'р                                              | _
            o: make object! [П: 1] o/п                               | 1
            """)
    void comparesWords(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
