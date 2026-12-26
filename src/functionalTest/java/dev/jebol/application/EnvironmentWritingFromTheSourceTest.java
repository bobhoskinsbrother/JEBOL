package dev.jebol.application;

import dev.jebol.adapter.host.ProcessEnvironment;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EnvironmentWritingFromTheSourceTest {

    private static Interpreter makeAnInterpreterReaching() {
        return Interpreter.createOn(
                AnInterpreter.standardPorts().withEnvironment(new ProcessEnvironment()),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.ENVIRONMENT));
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String answerTo(String source) {
        return answerTo(makeAnInterpreterReaching(), source);
    }

    private static String readTheErrorIdFrom(String source) {
        return answerTo("e: try [" + source + "] either error? e [e/id] ['no-error]");
    }

    @Test
    @DisplayName("a name may be written as a string or as a word, either way round")
    void takesANameWrittenEitherWay() {
        assertThat(answerTo("""
                set-env "JB_A" "one"
                set-env 'JB_B "two"
                reduce [get-env "JB_A" get-env 'JB_A get-env "JB_B" get-env 'JB_B]"""))
                .isEqualTo("[\"one\" \"one\" \"two\" \"two\"]");
    }

    @Test
    @DisplayName("a name that is neither a string nor a word is refused")
    void refusesANameThatIsNeither() {
        assertThat(readTheErrorIdFrom("get-env 42")).isEqualTo("expect-arg");
    }

    @Test
    @DisplayName("a name nothing holds answers none, and so does the empty name")
    void answersNoneForANameNothingHolds() {
        assertThat(answerTo("""
                reduce [get-env "JB_NEVER_SET_AT_ALL" get-env ""]"""))
                .isEqualTo("[_ _]");
    }

    @Test
    @DisplayName("setting a name changes what GET-ENV and LIST-ENV report")
    void reportsANameSet() {
        assertThat(answerTo("""
                answered: set-env "JB_C" "three"
                reduce [answered get-env "JB_C" select list-env "JB_C"]"""))
                .isEqualTo("[\"three\" \"three\" \"three\"]");
    }

    @Test
    @DisplayName("setting the same name twice keeps the second value")
    void keepsTheSecondOfTwoSettings() {
        assertThat(answerTo("""
                set-env "JB_D" "first"
                set-env "JB_D" "second"
                get-env "JB_D\"""")).isEqualTo("\"second\"");
    }

    @Test
    @DisplayName("an empty value is a value, not a way of removing the name")
    void keepsAnEmptyValue() {
        assertThat(answerTo("""
                set-env "JB_E" ""
                reduce [get-env "JB_E" true? find/only to block! list-env "JB_E"]"""))
                .isEqualTo("[\"\" #(true)]");
    }

    @Test
    @DisplayName("setting a name to none takes it away again")
    void removesANameSetToNone() {
        assertThat(answerTo("""
                set-env "JB_F" "here"
                set-env "JB_F" none
                reduce [get-env "JB_F" true? select list-env "JB_F"]"""))
                .isEqualTo("[_ #(false)]");
    }

    @Test
    @DisplayName("removing a name that was never there is quiet")
    void removesANameThatWasNeverThere() {
        assertThat(answerTo("set-env \"JB_NEVER_EITHER\" none")).isEqualTo("_");
    }

    @Test
    @DisplayName("a name that is empty or has = in it sets nothing, and SET-ENV gives unset")
    void setsNothingUnderAnImpossibleName() {
        assertThat(answerTo("""
                collect [
                    foreach name ["" "=" "=JB" "JB=I" "JB="] [
                        keep unset? set-env name "x"
                        keep unset? set-env name none
                        keep none? get-env name
                        keep find to block! list-env name
                    ]
                ]""")).isEqualTo("""
                [#(true) #(true) #(true) _ #(true) #(true) #(true) _ #(true) #(true) #(true) _ \
                #(true) #(true) #(true) _ #(true) #(true) #(true) _]""");
    }

    @Test
    @DisplayName("a zero character ends the name and the value")
    void endsNameAndValueAtAZeroCharacter() {
        assertThat(answerTo("""
                set-env "JB_J^@rest" "one^@two"
                reduce [get-env "JB_J" get-env "JB_J^@other" find to block! list-env "JB_J^@rest"]"""))
                .isEqualTo("""
                        ["one" "one" _]""");
    }

    @Test
    @DisplayName("a program still starts after a script has tried names and values no environment can hold")
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
            because = "it starts a program, and an Android app runs none: CALL refuses as a page's does")
    void startsAProgramAfterImpossibleNames() {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withEnvironment(new ProcessEnvironment())
                        .withProcesses(PlatformUnderTest.current().processes()),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.ENVIRONMENT)
                        .grant(HostService.PROCESSES));
        assertThat(answerTo(interpreter, String.format("""
                set-env "JB=K" "x"
                set-env "" "x"
                set-env "JB_K" "kept^@cut"
                seen: copy ""
                call/shell/wait/output {%s} seen
                reduce [trim/lines seen]""", TheShell.echo("JB_K")))).isEqualTo("""
                ["kept"]""");
    }

    @Test
    @DisplayName("a value that is neither text nor nothing is refused")
    void refusesAValueThatIsNeitherTextNorNothing() {
        assertThat(answerTo("""
                reduce [
                    either error? e: try [set-env "JB_G" 42] [e/id] ['no-error]
                    either error? e: try [set-env "JB_G" [a b]] [e/id] ['no-error]
                    either error? e: try [set-env "JB_G" 'word] [e/id] ['no-error]
                ]"""))
                .isEqualTo("[expect-arg expect-arg expect-arg]");
    }

    @Test
    @DisplayName("setting over a name the host had shadows it, and putting it back restores it")
    void shadowsAHostNameSetOver() {
        assertThat(answerTo("""
                was: get-env "HOME"
                set-env "HOME" "/somewhere-else"
                now: get-env "HOME"
                set-env "HOME" was
                reduce [now = "/somewhere-else" (get-env "HOME") = was]"""))
                .isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("a program started afterwards inherits what was set")
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
            because = "it starts a program, and an Android app runs none: CALL refuses as a page's does")
    void passesItToAStartedProgram() {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withEnvironment(new ProcessEnvironment())
                        .withProcesses(PlatformUnderTest.current().processes()),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.ENVIRONMENT)
                        .grant(HostService.PROCESSES));
        assertThat(answerTo(interpreter, String.format("""
                set-env "JB_CHILD" "inherited"
                seen: copy ""
                call/shell/wait/output {%s} seen
                trim/lines seen""", TheShell.echo("JB_CHILD"))))
                .isEqualTo("\"inherited\"");
    }

    @Test
    @DisplayName("without the environment grant, all three refuse")
    void refusesWithoutTheGrant() {
        Interpreter without = Interpreter.createOn(
                AnInterpreter.standardPorts().withEnvironment(new ProcessEnvironment()),
                OutputPort.discard(),
                Bounds.standard());
        assertThat(answerTo(without,
                "e: try [set-env \"JB_H\" \"x\"] either error? e [e/id] ['no-error]"))
                .isEqualTo("no-service");
        assertThat(answerTo(without,
                "e: try [get-env \"HOME\"] either error? e [e/id] ['no-error]"))
                .isEqualTo("no-service");
        assertThat(answerTo(without,
                "e: try [list-env] either error? e [e/id] ['no-error]"))
                .isEqualTo("no-service");
    }
}
