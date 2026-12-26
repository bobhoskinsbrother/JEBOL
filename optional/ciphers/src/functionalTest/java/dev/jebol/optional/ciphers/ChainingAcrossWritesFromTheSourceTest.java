package dev.jebol.optional.ciphers;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChainingAcrossWritesFromTheSourceTest {

    private static final String FIRST_BLOCK_CHAINED = """
            p: open make port! [
                scheme: 'crypt algorithm: 'AES-128-CBC
                key: #{2B7E151628AED2A6ABF7158809CF4F3C}
                init-vector: #{000102030405060708090A0B0C0D0E0F}
            ]
            write p #{6BC1BEE22E409F96E93D7E117393172A}
            first-block: enbase/flat read p 16
            """;

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("a second write is chained to the first")
    void chainsTheSecondWriteToTheFirst() {
        assertThat(answerTo(FIRST_BLOCK_CHAINED + """
                write p #{AE2D8A571E03AC9C9EB76FAC45AF8E51}
                reduce [first-block enbase/flat read p 16]"""))
                .isEqualTo("""
                        ["7649ABAC8119B246CEE98E9B12E9197D" "5086CB9B507219EE95DB113A917678B2"]""");
    }

    @Test
    @DisplayName("setting the vector again starts the chain again")
    void startsTheChainAgainWhenTheVectorIsSet() {
        assertThat(answerTo(FIRST_BLOCK_CHAINED + """
                modify p 'init-vector #{000102030405060708090A0B0C0D0E0F}
                write p #{AE2D8A571E03AC9C9EB76FAC45AF8E51}
                enbase/flat read p 16"""))
                .isEqualTo("\"BB4428E13712722750D4DBEC8294BBA0\"");
    }
}
