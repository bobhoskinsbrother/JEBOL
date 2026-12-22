package org.jebol.optional.view;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class TheTextTemplatesAreFilledFromTheSourceTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "font, name style size color offset space shadow",
            "para, origin margin indent tabs wrap? scroll align valign"})
    @DisplayName("view-funcs.reb fills the template system/standard declares as none")
    void isFilled(String template, String words) {
        String source = "form words-of system/standard/" + template;
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);

        assertThat(interpreter.display(interpreter.run(source))).contains(words);
    }
}
