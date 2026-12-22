package org.jebol.optional.imagecodecs;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("IMAGE refuses where the host supplied no codec")
class ImageWithoutAHostCodecFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("/LOAD is feature-na before it is a missing file")
    void refusesLoading() {
        assertThat(answerTo("e: try [image/load %picture.png] e/id")).isEqualTo("feature-na");
    }

    @Test
    @DisplayName("and /SAVE before it is a bad argument")
    void refusesSaving() {
        assertThat(answerTo("e: try [image/save none none] e/id")).isEqualTo("feature-na");
    }

    @Test
    @DisplayName("asked for nothing it answers nothing")
    void answersUnsetWithoutARefinement() {
        assertThat(answerTo("unset? image")).isEqualTo("#(true)");
    }
}
