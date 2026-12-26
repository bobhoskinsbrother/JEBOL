package dev.jebol.optional.product;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ABuildWithEveryPartIsBulkFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the full build is Bulk, as R3's Bulk product says, in system/product and in VERSION")
    void isBulk() {
        assertThat(answerTo("reduce [system/product type? system/product]")).isEqualTo("[Bulk #(word!)]");
        assertThat(answerTo("find/match version {REBOL/Bulk 3.22.5}")).isNotEqualTo("_");
        assertThat(answerTo("copy/part load version/data 2")).isEqualTo("[Rebol Bulk]");
    }
}
