package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ATracedProgramRunsAsItDoesUntracedTest {

    private static final class OutputAndErrors implements OutputPort {

        private final StringBuilder output = new StringBuilder();
        private final StringBuilder errors = new StringBuilder();

        @Override
        public void write(String text) {
            output.append(text);
        }

        @Override
        public void writeError(String text) {
            errors.append(text);
        }
    }

    private static OutputAndErrors run(String source) {
        OutputAndErrors written = new OutputAndErrors();
        Interpreter interpreter = AnInterpreter.createWithOutput(written);
        interpreter.defineNewWordsIn(source);
        interpreter.run(source);
        return written;
    }

    @ParameterizedTest(name = "{0} prints {1}")
    @DisplayName("RETURN, BREAK, CONTINUE and THROW do under a trace what they do without one")
    @CsvSource(delimiter = '|', textBlock = """
            f: func [x] [if x [return 5] 7] probe f true                          | 5
            n: 0 loop 3 [n: n + 1 if n = 1 [break]] probe n                       | 1
            n: 0 loop 3 [n: n + 1 continue n: 9] probe n                          | 3
            probe catch [throw 5]                                                 | 5
            probe catch/name [throw/name 6 'a] 'a                                 | 6
            f: func [] [parse "ab" ["a" (return 8)] 9] probe f                    | 8
            """)
    void controlFlowIsUnchanged(String source, String printed) {
        for (String tracing : new String[] {"trace off ", "trace on ", "trace/function on ", "trace/back on "}) {
            assertThat(run(tracing + source).output).hasToString(printed + "\n");
        }
    }

    @Test
    @DisplayName("the trace is written where errors go, so it stays out of the program's own output")
    void theTraceIsWrittenWhereErrorsGo() {
        OutputAndErrors written = run("""
                trace on print "mine" trace off
                """);

        assertThat(written.output).hasToString("mine\n");
        assertThat(written.errors).contains("--> print").doesNotContain("\nmine");
    }

    @Test
    @DisplayName("the kept lines are written where errors go too")
    void theKeptLinesAreWrittenWhereErrorsGo() {
        OutputAndErrors written = run("trace/back on 1 trace/back 100");

        assertThat(written.output).isEmpty();
        assertThat(written.errors).contains(" 3: 1\n");
    }

    @Test
    @DisplayName("a long trace keeps its last hundred thousand characters or so")
    void aLongTraceKeepsItsEnd() {
        OutputAndErrors written = run("trace/back on repeat i 20000 [i] trace/back 100000");

        assertThat(written.errors.length()).isBetween(90_000, 105_000);
        assertThat(written.errors).contains("1: i : 20000\n").doesNotContain("1: i : 1\n");
    }

    @Test
    @DisplayName("a character is never cut in half, where R3 cuts at the fiftieth byte")
    void aCharacterIsNeverCutInHalf() {
        assertThat(run("""
                s: "éééééééééééééééééééééééééééééééé" trace on s trace off
                """).errors).contains("""
                : s : "éééééééééééééééééééééééé
                """);
    }

    @Test
    @DisplayName("PARSE of a block shows the value it stands at, where R3 shows bytes of its memory")
    void parseOfBlockShowsItsValue() {
        assertThat(run("trace/function on parse [a 1] ['a integer!] trace off").errors).contains("""
                   Parse match: 'a
                   Parse input: a
                   Parse match: #(integer!)
                   Parse input: 1
                """);
    }

    @Test
    @DisplayName("an argument cut between two items is shown as cut, where R3 leaves out the dots")
    void anArgumentCutBetweenItems() {
        assertThat(run("""
                f: func [x][1] trace/function on f [skip to "b" copy x skip] trace off
                """).errors).contains("""
                --> f [skip to "b" copy x ...
                """);
    }

    @Test
    @DisplayName("TRACE returns unset, whichever way it is called")
    void traceReturnsUnset() {
        assertThat(run("print reduce [unset? trace off unset? trace/back false unset? trace/back 1]").output)
                .hasToString("true true true\n");
    }

    @Test
    @DisplayName("ON is a level of a hundred thousand")
    void onIsALevel() {
        String called = " f: func [x] [x * 2] f 5 trace off";

        assertThat(run("trace on" + called).errors).hasToString(run("trace 100000" + called).errors.toString());
    }

    @Test
    @DisplayName("a level past 32 bits is refused")
    void aLevelPast32BitsIsRefused() {
        assertThat(run("e: try [trace 2147483648] print e/id").output).hasToString("out-of-range\n");
    }
}
