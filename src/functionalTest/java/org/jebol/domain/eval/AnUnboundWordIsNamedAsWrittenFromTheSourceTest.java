package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnUnboundWordIsNamedAsWrittenFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "do reduce [to set-word! {zork} 1] | zork: | set-word!",
            "do reduce [to word! {zork}] | zork | word!",
            "do reduce [to get-word! {zork}] | :zork | get-word!",
            "set to word! {zork} 1 | zork | word!",
            "set reduce [to set-word! {zork}] 1 | zork: | set-word!",
            "get to word! {zork} | zork | word!",
            "get to set-word! {zork} | zork: | set-word!",
            "do reduce [to path! reduce [to word! {zork} 'a]] | zork | word!",
            "do reduce [to set-path! reduce [to word! {zork} 'a] 1] | zork | word!"})
    @DisplayName("the error for a word with no binding holds the word in the form it was written")
    void holdsTheWordAsWritten(String source, String word, String datatype) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id mold e/arg1 to word! type? e/arg1]"))
                .isEqualTo(String.format("""
                        [not-defined "%s" %s]""", word, datatype));
    }
}
