package org.jebol.optional.colors;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TheNamedColorsFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the colours are tuples a script can use from the start")
    void namesColours() {
        assertThat(answerTo("reduce [red coal reblue type? red]"))
                .isEqualTo("[255.0.0 64.64.64 38.58.108 #(tuple!)]");
    }

    @Test
    @DisplayName("a gob takes a colour by its name")
    void coloursGob() {
        assertThat(answerTo("g: make gob! [size: 20x20 color: red] g/color")).isEqualTo("255.0.0.255");
    }
}
