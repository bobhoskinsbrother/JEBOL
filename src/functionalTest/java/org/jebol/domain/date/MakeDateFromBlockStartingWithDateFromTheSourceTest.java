package org.jebol.domain.date;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MakeDateFromBlockStartingWithDateFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("a date followed by neither a time nor an integer is that date, the rest ignored")
    void dateFollowedByOtherIsThatDate() {
        assertThat(answerTo("make date! [1-Jan-2000 1-Jan-2000]")).isEqualTo("1-Jan-2000");
        assertThat(answerTo("make date! [1-Feb-2000 #{} 2 3.4]")).isEqualTo("1-Feb-2000");
        assertThat(answerTo("make date! [1-Jan-2000/3:00 {x} 5]")).isEqualTo("1-Jan-2000/3:00");
    }

    @Test
    @DisplayName("a date followed by a time still refuses anything left over after it")
    void dateAndTimeStillRefuseLeftovers() {
        assertThat(answerTo("e: try [make date! [1-Jan-2000 1:00 {x}]] e/id")).isEqualTo("bad-make-arg");
        assertThat(answerTo("make date! [1-Jan-2000 1:00]")).isEqualTo("1-Jan-2000/1:00");
    }
}
