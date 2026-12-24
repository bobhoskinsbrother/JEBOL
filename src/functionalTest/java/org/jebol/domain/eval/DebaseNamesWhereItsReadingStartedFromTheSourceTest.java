package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DebaseNamesWhereItsReadingStartedFromTheSourceTest {

    @ParameterizedTest(name = "{0} names position {1}")
    @DisplayName("DEBASE/PART names the position its reading started at, which a negative count moves back")
    @CsvSource(delimiter = '|', textBlock = """
            debase/part tail "YWI=" 65 -2           | 3
            debase/part tail "YWI=" 7 -9            | 1
            debase/part next "!!!!" 64 -1           | 1
            debase/part next "!!!!" 64 2            | 2
            debase/url/part tail "!!!!" 64 -2       | 3
            """)
    void namesWhereItStarted(String source, String position) {
        assertThat(Molder.mold(AnInterpreter.create()
                .run("e: try [" + source + "] reduce [e/id index? e/arg1]").value()))
                .isEqualTo("[invalid-data " + position + "]");
    }
}
