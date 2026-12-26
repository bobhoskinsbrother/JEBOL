package dev.jebol.optional.prebol;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ThePrebolModuleFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the module is stored at boot, as R3's Bulk stores it, and its word appears once it is imported")
    void waitsForImport() {
        assertThat(answerTo("""
                before: reduce [block? system/modules/prebol value? 'process-source]
                import 'prebol
                append before value? 'process-source""")).isEqualTo("[#(true) #(false) #(true)]");
    }

    @Test
    @DisplayName("PROCESS-SOURCE runs the directives in a block, in place")
    void runsDirectives() {
        assertThat(answerTo("""
                import 'prebol
                b: [a #do [1 + 1] #if [true] [yes] #either [false] [x] [y] b]
                reduce [process-source b 0 b = [a 2 yes y b]]""")).isEqualTo("[0 #(true)]");
    }

    @Test
    @DisplayName("a directive that gives none leaves nothing, and #comments stays where it stands")
    void dropsNone() {
        assertThat(answerTo("""
                import 'prebol
                b: [#do [none] z #comments off q]
                reduce [process-source/only b 5 b = [z #comments off q]]""")).isEqualTo("[5 #(true)]");
    }
}
