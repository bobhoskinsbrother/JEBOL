package org.jebol.application;

import org.jebol.adapter.host.ProcessEnvironment;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(LetsGoOfHeldFiles.class)
class APolicyCannotBeLiftedByWhatItConfinesTest {

    private static final String THE_FILE_IS_REFUSED = "[security %/app/in.txt]";

    @TempDir
    Path root;

    private final StringBuilder printed = new StringBuilder();

    private Interpreter interpreter;

    @BeforeEach
    void layOutAnApp() throws IOException {
        Files.createDirectories(root.resolve("app"));
        TextFiles.write(root.resolve("app").resolve("in.txt"), "inside");
        interpreter = makeInterpreterWithKeys("");
    }

    private Interpreter makeInterpreterWithKeys(String keys) {
        Bounds everything = Bounds.standard();
        for (HostService service : HostService.values()) {
            everything = everything.grant(service);
        }
        Interpreter made = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(LetsGoOfHeldFiles.rootFileSystem(root))
                        .withEnvironment(new ProcessEnvironment())
                        .withProcesses(PlatformUnderTest.current().processes())
                        .withNetwork(AnInterpreter.socket())
                        .withConsole(new KeysTypedAtATerminal(keys)),
                printed::append,
                everything);
        answerTo(made, "cd %/app/");
        return made;
    }

    private static String answerTo(Interpreter asked, String source) {
        asked.defineNewWordsIn(source);
        return asked.display(asked.run(source));
    }

    private String answerTo(String source) {
        return answerTo(interpreter, source);
    }

    private String refusalOf(String source) {
        return answerTo("e: try [" + source + "] either error? e [reduce [e/id e/arg1]] ['no-error]");
    }

    @Nested
    @DisplayName("once SECURE itself is at throw")
    class SecureAtThrow {

        @ParameterizedTest(name = "secure {0}")
        @ValueSource(strings = {"[file allow]", "allow", "none", "[secure allow]", "[file ask]"})
        @DisplayName("no other policy is taken, and the ones in force stay")
        void takesNoOtherPolicy(String policy) {
            answerTo("secure [file throw secure throw]");

            assertThat(answerTo("e: try [secure " + policy + "] e/id")).isEqualTo("security");
            assertThat(refusalOf("read %in.txt")).isEqualTo(THE_FILE_IS_REFUSED);
        }

        @Test
        @DisplayName("SECURE QUERY still says what is in force")
        void stillAnswersQuery() {
            answerTo("secure [file throw secure throw]");

            assertThat(answerTo("reduce [select secure query 'file select secure query 'secure]"))
                    .isEqualTo("[throw throw]");
        }

        @Test
        @DisplayName("SECURE THROW puts it there with all the others")
        void isPutThereByOneWord() {
            answerTo("secure throw");

            assertThat(answerTo("e: try [secure allow] e/id")).isEqualTo("security");
        }
    }

    @Nested
    @DisplayName("with SECURE at ask")
    class SecureAtAsk {

        @Test
        @DisplayName("a change is made when the person at the terminal says yes")
        void changesOnYes() {
            interpreter = makeInterpreterWithKeys("y");
            answerTo("secure [file throw secure ask]");

            answerTo("secure [file allow]");

            assertThat(answerTo("to string! read %in.txt")).isEqualTo("{inside}".replace('{', '"').replace('}', '"'));
            assertThat(printed.toString()).contains("MODIFY security policy");
        }

        @Test
        @DisplayName("and is refused when they say no")
        void refusesOnNo() {
            interpreter = makeInterpreterWithKeys("n");
            answerTo("secure [file throw secure ask]");

            assertThat(answerTo("e: try [secure [file allow]] e/id")).isEqualTo("security");
            assertThat(refusalOf("read %in.txt")).isEqualTo(THE_FILE_IS_REFUSED);
        }

        @Test
        @DisplayName("SECURE at quit ends the run with 101")
        void quits() {
            answerTo("secure [secure quit]");
            interpreter.defineNewWordsIn("secure [file allow] print {after}");

            ScriptOutcome outcome = interpreter.run("secure [file allow] print {after}");

            assertThat(outcome.conclusion()).isEqualTo(Conclusion.QUIT_EARLY);
            assertThat(printed.toString()).doesNotContain("after");
        }
    }

    @Nested
    @DisplayName("a script that takes the interpreter apart gains nothing")
    class TakingItApart {

        @BeforeEach
        void confine() {
            answerTo("secure [file throw secure throw]");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "inside: context? first find body-of :secure 'pol-obj  inside/check: off  secure [file allow]",
                "inside: context? first find body-of :secure 'pol-obj  inside/pol-obj/file: 0.0.0",
                "do reduce [last find/last body-of :secure 'set-policies make object! [file: 0.0.0]]",
                "change-policies make object! [file: 0.0.0 secure: 0.0.0]",
                "lib/cause-error: func [a b c] []  secure [file allow]",
                "lib/if: func [a b] []  secure [file allow]",
                "unprotect 'system  lib/system: make object! []",
                "unprotect 'system  system/state: none",
                "unprotect 'system  set 'system none",
                "unprotect/words system  system/state: make object! [policies: none]",
                "system/state/policies: make object! [file: 0.0.0]",
                "unset in lib 'secure",
                "secure query  clear secure query",
        })
        @DisplayName("whatever it changes, the file is still refused")
        void staysConfined(String attempt) {
            answerTo("read-file: :read  refused: func [e] [reduce [e/id e/arg1]]");

            answerTo("try [" + attempt + "]");

            assertThat(answerTo("e: try [read-file %in.txt] refused e")).isEqualTo(THE_FILE_IS_REFUSED);
        }

        @Test
        @DisplayName("a policy read back and written into is a copy")
        void readsBackCopy() {
            interpreter = makeInterpreterWithKeys("");
            answerTo("secure [file throw]");

            answerTo("taken: policies-in-force taken/file: 0.0.0");

            assertThat(refusalOf("read %in.txt")).isEqualTo(THE_FILE_IS_REFUSED);
        }
    }

    @Test
    @DisplayName("a script cannot answer the question put to the person at the terminal")
    void cannotAnswerForThePerson() {
        interpreter = makeInterpreterWithKeys("n");
        answerTo("secure [file ask]");

        answerTo("""
                try [lib/read-key: does [#"y"]]
                try [lib/tty?: does [true]]
                try [lib/find: func [a b] [true]]
                try [unprotect 'system system/state/confirm-policy: func [a b c] [true]]""");

        assertThat(answerTo("e: try [read %in.txt] e/id")).isEqualTo("security");
    }

    @Test
    @DisplayName("nor change what the question says is being asked for")
    void cannotRewordTheQuestion() {
        interpreter = makeInterpreterWithKeys("n");
        answerTo("secure [file ask]");

        answerTo("try [lib/print: func [a] []] try [lib/prin: func [a] []] try [read %in.txt]");

        assertThat(printed.toString()).contains("READ file").contains("/app/in.txt");
    }

    @Test
    @DisplayName("nor send the person's terminal codes through the name it asks for")
    void cannotDrawOverTheQuestion() {
        interpreter = makeInterpreterWithKeys("n");
        answerTo("secure [file ask]");

        answerTo("""
                try [read %"/app/in^(1B)[2Jout.txt"]""");

        assertThat(printed.toString()).doesNotContain("\u001B[2J");
    }
}
