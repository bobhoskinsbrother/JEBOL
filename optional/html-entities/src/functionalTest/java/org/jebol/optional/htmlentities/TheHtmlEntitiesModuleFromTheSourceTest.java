package org.jebol.optional.htmlentities;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TheHtmlEntitiesModuleFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the codec appears once the module is imported")
    void codecWaitsForImport() {
        assertThat(answerTo("""
                before: none? find codecs 'html-entities
                import 'html-entities
                reduce [before object? codecs/html-entities]""")).isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("named, decimal and hexadecimal entities decode, and an unknown one stays as written")
    void decodesEntities() {
        assertThat(answerTo("""
                import 'html-entities
                {♥AB&&unknown;&} == decode 'html-entities {&hearts;&#65;&#x42;&amp;&unknown;&}"""))
                .isEqualTo("#(true)");
    }
}
