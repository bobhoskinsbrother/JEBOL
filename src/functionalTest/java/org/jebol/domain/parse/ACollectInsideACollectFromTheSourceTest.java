package org.jebol.domain.parse;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ACollectInsideACollectFromTheSourceTest {

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a COLLECT that is itself the rule of a COLLECT fills a block inside the answer")
    @CsvSource(delimiter = '|', textBlock = """
            parse [] [collect collect []]                         | [[]]
            parse "a" [collect collect [keep skip]]               | [[#"a"]]
            parse "a" [collect opt collect [keep skip]]           | [[#"a"]]
            parse "ab" [collect [collect [keep skip] keep skip]]  | [[#"a"] #"b"]
            parse "a" [collect [keep skip]]                       | [#"a"]
            parse "a" [collect []]                                | []
            """)
    void fillsABlockInside(String source, String expected) {
        assertThat(Molder.mold(AnInterpreter.create().run(source).value())).isEqualTo(expected);
    }
}
