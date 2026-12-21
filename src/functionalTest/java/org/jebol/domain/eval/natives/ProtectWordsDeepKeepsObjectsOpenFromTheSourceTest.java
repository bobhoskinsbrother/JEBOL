package org.jebol.domain.eval.natives;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProtectWordsDeepKeepsObjectsOpenFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("PROTECT/WORDS/DEEP locks the words of nested objects but leaves them open to new words")
    void nestedObjectsStayOpen() {
        assertThat(answerTo("o: object [a: object [b: 1]] protect/words/deep 'o append o/a [d: 2] o/a/d"))
                .isEqualTo("2");
        assertThat(answerTo("o: object [x: reduce [1 object [b: 1]]] protect/words/deep 'o append o/x/2 [d: 2] o/x/2/d"))
                .isEqualTo("2");
        assertThat(answerTo("o: object [a: object [b: 1]] protect/words/deep 'o e: try [o/a/b: 5] e/id"))
                .isEqualTo("locked-word");
    }

    @Test
    @DisplayName("PROTECT/WORDS/DEEP still protects the blocks inside, and PROTECT/DEEP closes the objects")
    void blocksAndPlainDeepStillProtect() {
        assertThat(answerTo("o: object [c: [1 2]] protect/words/deep 'o e: try [append o/c 3] e/id"))
                .isEqualTo("protected");
        assertThat(answerTo("o: object [a: object [b: 1]] protect/deep 'o e: try [append o/a [d: 2]] e/id"))
                .isEqualTo("protected");
    }

    @Test
    @DisplayName("so a script can add a category or an id to the error catalogue, as a module does")
    void errorCatalogueTakesNewEntries() {
        assertThat(answerTo("put system/catalog/errors 'Mine make object! [code: 1000 type: {mine}] "
                + "append system/catalog/errors/Script [mine: {x}] "
                + "reduce [system/catalog/errors/Mine/code system/catalog/errors/Script/mine]"))
                .isEqualTo("""
                        [1000 "x"]""");
        assertThat(answerTo("e: try [system/catalog/errors/Script/no-value: {x}] e/id")).isEqualTo("locked-word");
    }
}
