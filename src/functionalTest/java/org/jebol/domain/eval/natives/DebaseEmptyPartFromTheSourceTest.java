package org.jebol.domain.eval.natives;

import org.jebol.application.AnInterpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DebaseEmptyPartFromTheSourceTest {

    private static String answerTo(String source) {
        return AnInterpreter.displayCase(source);
    }

    @Test
    @DisplayName("DEBASE/PART of nothing is an empty binary before the base is looked at")
    void emptyPartIsEmptyBinaryWhateverTheBase() {
        assertThat(answerTo("debase/part {0000010000000001} 1 0")).isEqualTo("#{}");
        assertThat(answerTo("debase/part {QUJD} 64 -1")).isEqualTo("#{}");
    }

    @Test
    @DisplayName("DEBASE/PART of something still checks the base and the data")
    void nonEmptyPartStillChecks() {
        assertThat(answerTo("e: try [debase/part {0000} 1 2] e/id")).isEqualTo("invalid-data");
        assertThat(answerTo("e: try [debase/part {QUJD} 64 2] e/id")).isEqualTo("invalid-data");
        assertThat(answerTo("debase/part {QUJD} 64 4")).isEqualTo("#{414243}");
    }
}
