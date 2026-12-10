package org.jebol.adapter.cli;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.adapter.host.JavaProcess;
import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReplEndToEndTest {

    private static String session(String... linesTyped) {
        String typed = String.join("\n", List.of(linesTyped)) + "\nquit\n";
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        PrintStream output = new PrintStream(captured, true, StandardCharsets.UTF_8);

        Interpreter interpreter = AnInterpreter.createWithOutput(new StreamOutput(output));
        new Repl(interpreter, new BufferedReader(new StringReader(typed)), output).run();

        return captured.toString(StandardCharsets.UTF_8);
    }

    @Nested
    @DisplayName("the schemes Rebol declares, at the prompt")
    class TheSchemesAtThePrompt {

        @Test
        @DisplayName("a name Rebol declares is there to be asked about")
        void includeADeclaredScheme() {
            assertThat(session("object? get in system/schemes (quote udp)",
                    "object? get in system/schemes (quote clipboard)"))
                    .contains("== #(true)");
        }

        @Test
        @DisplayName("opening one says the device is missing, not that the scheme is")
        void sayTheDeviceIsMissingOnOpening() {
            assertThat(session("failure: try [open udp://:40999] failure/id"))
                    .contains("no-service")
                    .doesNotContain("no-scheme");
        }

        @Test
        @DisplayName("and a name nobody declares still says there is no such scheme")
        void sayNoSchemeForAnUndeclaredName() {
            assertThat(session("failure: try [open frobozz://] failure/id"))
                    .contains("no-scheme");
        }
    }

    private static String sessionWithFiles(Path directory, String... linesTyped) {
        String typed = String.join("\n", List.of(linesTyped)) + "\nquit\n";
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        PrintStream output = new PrintStream(captured, true, StandardCharsets.UTF_8);

        Interpreter interpreter = Interpreter.createOn(
                org.jebol.application.AnInterpreter.standardPorts().withFiles(
                        FileSystemPort.rootFileSystem(directory)),
                new StreamOutput(output),
                org.jebol.application.Bounds.standard()
                        .grant(org.jebol.domain.host.HostService.FILES));
        new Repl(interpreter, new BufferedReader(new StringReader(typed)), output).run();

        return captured.toString(StandardCharsets.UTF_8);
    }

    @Nested
    @DisplayName("arithmetic, the way the guide's first example reads")
    class Arithmetic {

        @Test
        void addsTwoNumbers() {
            assertThat(session("1 + 2")).contains("== 3");
        }

        @Test
        @DisplayName("with no precedence: 2 + 3 * 4 is 20")
        void hasNoOperatorPrecedence() {
            assertThat(session("2 + 3 * 4")).contains("== 20");
        }

        @Test
        @DisplayName("a paren is the only way to group")
        void parensGroup() {
            assertThat(session("2 + (3 * 4)")).contains("== 14");
        }

        @Test
        @DisplayName("an operator reaches into a prefix argument")
        void operatorsBindInsidePrefixArguments() {
            assertThat(session("add 1 2 * 3")).contains("== 7");
        }

        @Test
        @DisplayName("prefix calls nest without parens")
        void prefixCallsNest() {
            assertThat(session("add 1 add 2 3")).contains("== 6");
        }
    }

    @Nested
    @DisplayName("words and assignment")
    class Words {

        @Test
        void assignsAndReadsBack() {
            assertThat(session("total: 10", "total * 2")).contains("== 20");
        }

        @Test
        @DisplayName("a set-word produces what it assigned, so chains work")
        void chainAssignments() {
            assertThat(session("a: b: 7", "add a b")).contains("== 14");
        }

        @Test
        @DisplayName("a lit-word gives the word, not what it names")
        void litWordsAreNotLookedUp() {
            assertThat(session("x: 1", "'x")).contains("== x");
        }
    }

    @Nested
    @DisplayName("conditional truth, where REBOL surprises people")
    class ConditionalTruth {

        @Test
        @DisplayName("zero is a value, so zero is true")
        void zeroIsTrue() {
            assertThat(session("if 0 [\"taken\"]")).contains("== \"taken\"");
        }

        @Test
        void treatsAnEmptyBlockAsTrue() {
            assertThat(session("if [] [\"taken\"]")).contains("== \"taken\"");
        }

        @Test
        void treatsNoneAsFalse() {
            assertThat(session("if none [\"taken\"]")).contains("== _");
        }

        @Test
        @DisplayName("any returns the value, which is how defaults are written")
        void returnsAValueFromAny() {
            assertThat(session("any [none none 100]")).contains("== 100");
        }
    }

    @Nested
    @DisplayName("errors end the expression, never the session")
    class Errors {

        @Test
        void divisionByZeroIsReported() {
            assertThat(session("divide 1 0")).contains("** Math error: attempt to divide by zero");
        }

        @Test
        @DisplayName("and the prompt comes back afterwards")
        void leaveTheSessionRunning() {
            String transcript = session("divide 1 0", "1 + 1");

            assertThat(transcript).contains("** Math error: attempt to divide by zero");
            assertThat(transcript).contains("== 2");
        }

        @Test
        @DisplayName("a word nobody defined is reported, not a crash")
        void reportAnUndefinedWord() {
            String transcript = session("nosuchword", "2 + 2");

            assertThat(transcript).contains("** Script error: nosuchword has no value");
            assertThat(transcript).contains("== 4");
        }

        @Test
        @DisplayName("a syntax error is reported like any other")
        void reportASyntaxError() {
            String transcript = session("1 + ]", "3 + 3");

            assertThat(transcript).contains("error");
            assertThat(transcript).contains("== 6");
        }
    }

    @Nested
    @DisplayName("printing goes through the output port")
    class Printing {

        @Test
        void printWritesItsArgument() {
            assertThat(session("print \"hello from JEBOL\"")).contains("hello from JEBOL");
        }

        @Test
        @DisplayName("print itself returns nothing, so nothing is echoed for it")
        void printEchoesNoResult() {
            String transcript = session("print \"once\"");

            assertThat(transcript).contains("once");
            assertThat(transcript).doesNotContain("== ");
        }
    }

    @Nested
    @DisplayName("multi-line input")
    class MultiLineInput {

        @Test
        @DisplayName("an unclosed block asks for more rather than failing")
        void continuesAnUnclosedBlock() {
            assertThat(session("either true [", "  \"yes\"", "][", "  \"no\"", "]"))
                    .contains("== \"yes\"");
        }

        @Test
        @DisplayName("a string spanning lines is not an unclosed block")
        void spansLinesWithBracedStrings() {
            assertThat(session("length? {one", "two}")).contains("== 7");
        }
    }

    @Nested
    @DisplayName("series behave as series")
    class Series {

        @Test
        void appendMutatesAndIsVisible() {
            assertThat(session("name: \"world\"", "append name \"!\"", "name"))
                    .contains("== \"world!\"");
        }

        @Test
        void countCharactersForLength() {
            assertThat(session("length? \"abc\"")).contains("== 3");
        }

        @Test
        @DisplayName("an astral character counts as one")
        void countCodepointsForLength() {
            assertThat(session("length? \"a😀b\"")).contains("== 3");
        }

        @Test
        void takeTheHeadForFirst() {
            assertThat(session("first [a b c]")).contains("== a");
        }
    }

    @Nested
    @DisplayName("reading text as data, a value at a time")
    class ReadingSourceText {

        @Test
        @DisplayName("a walk through three lines names each line it reaches")
        void keepsAWalksOwnLineCount() {
            String session = session(
                    "code: rejoin [{first} newline {second} newline {third}]",
                    "line: 1",
                    "set [value code line] transcode/next/line :code :line",
                    "reduce [value line]",
                    "set [value code line] transcode/next/line :code :line",
                    "reduce [value line]",
                    "set [value code line] transcode/next/line :code :line",
                    "reduce [value line]");

            assertThat(session)
                    .contains("== [first 1]")
                    .contains("""
                            == [
                                second 2
                            ]""")
                    .contains("""
                            == [
                                third 3
                            ]""");
        }

        @Test
        @DisplayName("and a mistake on the fourth line is reported as the fourth line")
        void namesTheFailingLineInTheWholeFile() {
            assertThat(session(
                    "e: try [transcode/line \"1d\" 4]",
                    "e/near"))
                    .contains("== \"(line 4) 1d\"");
        }

        @Test
        @DisplayName("and asking to start counting from nothing is refused, not guessed at")
        void refusesAStartOfZero() {
            assertThat(session("transcode/line {1 2} 0"))
                    .contains("** Script error: value out of range: 0");
        }
    }

    @Nested
    @DisplayName("modules, typed the way a person types them")
    class Modules {

        @Test
        @DisplayName("a module typed at the prompt answers a module")
        void answerATypedModule() {
            assertThat(session("module? make module! [[Title: \"t\"] [a: 1]]"))
                    .contains("== #(true)");
        }

        @Test
        @DisplayName("none of a module's words are left behind in the session")
        void keepTheirWordsOutOfTheSession() {
            String transcript = session(
                    "m: make module! [[Title: \"t\" Exports: [shown]] "
                            + "[shown: 1 kept-back: 2]]",
                    "value? 'kept-back",
                    "value? 'shown",
                    "m/shown");

            assertThat(transcript.split("== #\\(false\\)", -1))
                    .as("neither the private word nor the exported one is in the session")
                    .hasSize(3);
            assertThat(transcript)
                    .as("and the module itself still holds the value")
                    .contains("== 1");
        }

        @Test
        @DisplayName("EXP answers a number at the prompt, not a block")
        void expAnswersANumber() {
            assertThat(session("exp 0")).contains("== 1");
        }

        @Test
        @DisplayName("DECODE-URL is a function at the prompt, not none")
        void decodeUrlIsAFunction() {
            assertThat(session("any-function? :decode-url")).contains("== #(true)");
        }

        @Test
        @DisplayName("a log function writes a line, which is the whole point of the five")
        void writeWithALogFunction() {
            assertThat(session("log-info 'app \"a message\"")).contains("a message");
        }
    }

    @Nested
    @DisplayName("the session survives whatever is typed at it")
    class Robustness {

        @Test
        @DisplayName("nesting past the limit is an ordinary error, not a crash")
        void absurdNestingIsAnOrdinaryError() {
            String deeplyNested = "(".repeat(20_000) + "1" + ")".repeat(20_000);

            String transcript = session(deeplyNested, "1 + 1");

            assertThat(transcript)
                    .as("nesting past the limit must be reported as a REBOL error")
                    .contains("error");
            assertThat(transcript)
                    .as("and the session must still be usable afterwards")
                    .contains("== 2");
        }

        @Test
        @DisplayName("nesting just inside the limit still works")
        void deepButLegalNestingWorks() {
            int depth = 900;
            String nested = "(".repeat(depth) + "1" + ")".repeat(depth);

            assertThat(session(nested))
                    .as("real source never nests this deep, but it must not break")
                    .contains("== 1");
        }

        @Test
        void survivesEmptyInput() {
            assertThat(session("", "", "1 + 1")).contains("== 2");
        }
    }

    private static String sessionWithProcesses(String... linesTyped) {
        String typed = String.join("\n", List.of(linesTyped)) + "\nquit\n";
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        PrintStream output = new PrintStream(captured, true, StandardCharsets.UTF_8);

        Interpreter interpreter = Interpreter.createOn(
                org.jebol.application.AnInterpreter.standardPorts().withProcesses(new JavaProcess()),
                new StreamOutput(output),
                org.jebol.application.Bounds.standard()
                        .grant(org.jebol.domain.host.HostService.PROCESSES));
        new Repl(interpreter, new BufferedReader(new StringReader(typed)), output).run();

        return captured.toString(StandardCharsets.UTF_8);
    }

    @Nested
    @DisplayName("running another program, for real")
    class RunningAnotherProgram {

        @Test
        @DisplayName("what echo prints lands in the caller's buffer")
        void landsWhatEchoPrintsInTheBuffer() {
            String transcript = sessionWithProcesses(
                    "buf: copy {}",
                    "call/wait/output [{echo} {hello from a child}] buf",
                    "buf");

            assertThat(transcript).contains("hello from a child");
        }

        @Test
        @DisplayName("the shell reads only the first entry as its command line")
        void readsOnlyTheFirstShellEntry() {
            String transcript = sessionWithProcesses(
                    "buf: copy {}",
                    "call/wait/shell/output [{echo} {spilled}] buf",
                    "find buf {spilled}");

            assertThat(transcript)
                    .as("later entries are the shell's positional parameters,"
                            + " not part of the command line")
                    .contains("== _");
        }

        @Test
        @DisplayName("a program that is not there is an error, not a hang")
        void failsForAMissingProgram() {
            String transcript = sessionWithProcesses(
                    "call [{jebol-no-such-program-e2e}]",
                    "1 + 1");

            assertThat(transcript)
                    .contains("error")
                    .as("the mistake ends the expression, never the session")
                    .contains("== 2");
        }
    }

    @Nested
    @DisplayName("writing a file, the way a script keeps a list")
    class WritingAFile {

        @Test
        @DisplayName("lines written, a line appended, the whole read back")
        void growsAListALineAtATime(@TempDir Path directory) {
            String transcript = sessionWithFiles(directory,
                    "write/lines %list.txt [{milk} {eggs}]",
                    "write/append %list.txt {jam^/}",
                    "length? read %list.txt");

            assertThat(transcript)
                    .as("milk, eggs and jam, each with its line feed, is 14")
                    .contains("== 14");
        }

        @Test
        @DisplayName("a correction seeks back and overwrites in place")
        void overwritesACorrectionInPlace(@TempDir Path directory) {
            String transcript = sessionWithFiles(directory,
                    "write %score.txt {score 0}",
                    "write/seek %score.txt {9} 6",
                    "read/string %score.txt");

            assertThat(transcript).contains("== \"score 9\"");
        }

        @Test
        @DisplayName("a negative bound is reported as an error, not obeyed")
        void reportsANegativeBound(@TempDir Path directory) {
            String transcript = sessionWithFiles(directory,
                    "write/part %a.txt {abc} -1",
                    "1 + 1");

            assertThat(transcript)
                    .contains("** Script error: value out of range: -1")
                    .as("the mistake ends the expression, never the session")
                    .contains("== 2");
        }
    }

    @Nested
    @DisplayName("a script named on the command line")
    class AScriptOnTheCommandLine {

        private static Ran run(Path directory, String... arguments) {
            ByteArrayOutputStream captured = new ByteArrayOutputStream();
            ByteArrayOutputStream reported = new ByteArrayOutputStream();
            int status = Repl.runCommandLine(arguments,
                    new PrintStream(captured, true, StandardCharsets.UTF_8),
                    new PrintStream(reported, true, StandardCharsets.UTF_8),
                    directory.toString());
            return new Ran(status, captured.toString(StandardCharsets.UTF_8),
                    reported.toString(StandardCharsets.UTF_8));
        }

        private record Ran(int exitStatus, String printed, String reported) {
        }

        private static Path writeAScriptSaying(
                Path directory, String fileName, String source)
                throws IOException {

            Path written = directory.resolve(fileName);
            Files.writeString(written, source);
            return written;
        }

        @Test
        @DisplayName("runs, prints what it prints, and leaves with nought")
        void runs(@TempDir Path directory) throws Exception {
            writeAScriptSaying(directory, "hello.r3", "print [{two and two is} 2 + 2]\n");

            Ran ran = run(directory, directory.resolve("hello.r3").toString());

            assertThat(ran.printed()).isEqualTo("two and two is 4\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("a script with a header runs the same way")
        void aheaderChangesNothing(@TempDir Path directory)
                throws Exception {
            writeAScriptSaying(directory, "hdr.r3",
                    "Rebol [Title: {T}]\nprint {with header}\n");

            assertThat(run(directory, directory.resolve("hdr.r3").toString())
                    .printed()).isEqualTo("with header\n");
        }

        @Test
        @DisplayName("and counts relative paths from its own directory, not the caller's")
        void itcountsFromItsOwnDirectory(@TempDir Path directory)
                throws Exception {

            Path beside = directory.resolve("beside");
            Files.createDirectory(beside);
            Files.writeString(beside.resolve("data.txt"), "found it");
            Files.writeString(beside.resolve("reader.r3"),
                    "print read/string %data.txt\n");

            Ran ran = run(directory, beside.resolve("reader.r3").toString());

            assertThat(ran.printed()).isEqualTo("found it\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("a directory is an app, and the main.reb in it is what runs")
        void runsADirectorysMain(@TempDir Path directory)
                throws Exception {

            Path app = directory.resolve("app");
            Files.createDirectory(app);
            Files.writeString(app.resolve("data.txt"), "its own file");
            writeAScriptSaying(app, "main.reb",
                    "print join {from the app: } read/string %data.txt\n");

            Ran ran = run(directory, app.toString());

            assertThat(ran.printed()).isEqualTo("from the app: its own file\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("and an app.reb in it names the script that runs, with entry:")
        void runsTheEntryAppRebNames(@TempDir Path directory) throws Exception {
            Path app = directory.resolve("app");
            Files.createDirectory(app);
            Files.writeString(app.resolve("app.reb"), """
                    title: "Notes"
                    entry: %start.reb
                    """);
            writeAScriptSaying(app, "start.reb", "print {started from start.reb}\n");
            writeAScriptSaying(app, "main.reb", "print {not this one}\n");

            Ran ran = run(directory, app.toString());

            assertThat(ran.printed()).isEqualTo("started from start.reb\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("and an app.reb's colour: and look: reach the script as system/options/app-colour and app-look")
        void theAppsColourAndLookReachTheScript(@TempDir Path directory) throws Exception {
            Path app = directory.resolve("app");
            Files.createDirectory(app);
            Files.writeString(app.resolve("app.reb"), """
                    title: "Notes"
                    colour: 0.120.215
                    look: r3-2010
                    """);
            writeAScriptSaying(app, "main.reb", "print [system/options/app-colour system/options/app-look]\n");

            Ran ran = run(directory, app.toString());

            assertThat(ran.reported()).isEmpty();
            assertThat(ran.printed()).isEqualTo("0.120.215 r3-2010\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("and an app.reb with no colour: or look: leaves none and material")
        void anAppWithNeitherHasNoneAndMaterial(@TempDir Path directory) throws Exception {
            Path app = directory.resolve("app");
            Files.createDirectory(app);
            Files.writeString(app.resolve("app.reb"), """
                    title: "Notes"
                    """);
            writeAScriptSaying(app, "main.reb", "print [system/options/app-colour system/options/app-look]\n");

            Ran ran = run(directory, app.toString());

            assertThat(ran.reported()).isEmpty();
            assertThat(ran.printed()).isEqualTo("none material\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("and an app.reb with no entry: leaves main.reb as what runs")
        void runsMainWhenAppRebNamesNoEntry(@TempDir Path directory) throws Exception {
            Path app = directory.resolve("app");
            Files.createDirectory(app);
            Files.writeString(app.resolve("app.reb"), """
                    title: "Notes"
                    """);
            writeAScriptSaying(app, "main.reb", "print {from main.reb}\n");

            Ran ran = run(directory, app.toString());

            assertThat(ran.printed()).isEqualTo("from main.reb\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("and an entry: outside the app's directory is refused")
        void refusesAnEntryOutsideTheApp(@TempDir Path directory) throws Exception {
            Path app = directory.resolve("app");
            Files.createDirectory(app);
            Files.writeString(app.resolve("app.reb"), """
                    entry: %../elsewhere.reb
                    """);
            writeAScriptSaying(directory, "elsewhere.reb", "print {escaped}\n");

            assertThatThrownBy(() -> run(directory, app.toString()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("entry");
        }

        @Test
        @DisplayName("and a directory with no main.reb says what an app needs")
        void refusesADirectoryWithNoMain(@TempDir Path directory)
                throws Exception {

            Path empty = directory.resolve("empty");
            Files.createDirectory(empty);

            assertThatThrownBy(() -> run(directory, empty.toString()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("main.reb");
        }

        @Test
        @DisplayName("it can say where it is, where it came from and what followed it")
        void itcanSayWhereItIs(@TempDir Path directory) throws Exception {
            writeAScriptSaying(directory, "where.r3",
                    "print [what-dir system/options/script system/options/path]\n"
                    + "print mold system/options/args\n");

            Ran ran = run(directory,
                    directory.resolve("where.r3").toString(), "one", "two");

            assertThat(ran.printed())
                    .contains(directory.resolve("where.r3").toString())
                    .contains("[\"one\" \"two\"]");
        }

        @Test
        @DisplayName("QUIT/RETURN decides the number the process leaves with")
        void quitDecidesTheStatus(@TempDir Path directory)
                throws Exception {
            writeAScriptSaying(directory, "q.r3", "quit/return 42\n");

            assertThat(run(directory, directory.resolve("q.r3").toString())
                    .exitStatus()).isEqualTo(42);
        }

        @Test
        @DisplayName("a script that fails says so and leaves with one")
        void leavesWithOneWhenItFails(@TempDir Path directory)
                throws Exception {
            writeAScriptSaying(directory, "boom.r3", "print {before} 1 / 0 print {after}\n");

            Ran ran = run(directory, directory.resolve("boom.r3").toString());

            assertThat(ran.printed())
                    .as("nothing after the failure runs")
                    .isEqualTo("before\n");
            assertThat(ran.reported()).contains("attempt to divide by zero");
            assertThat(ran.exitStatus()).isEqualTo(1);
        }

        @Test
        @DisplayName("a path that names nothing is a failure, not a console")
        void failsWhenMissing(@TempDir Path directory) {
            Ran ran = run(directory, directory.resolve("nope.r3").toString());

            assertThat(ran.reported()).contains("nope.r3");
            assertThat(ran.exitStatus()).isEqualTo(1);
        }

        @Test
        @DisplayName("and it is granted the machine, as a shell tool has to be")
        void itisGrantedTheMachine(@TempDir Path directory)
                throws Exception {
            writeAScriptSaying(directory, "writes.r3",
                    "write %made.txt {by the script} print read/string %made.txt\n");

            Ran ran = run(directory, directory.resolve("writes.r3").toString());

            assertThat(ran.printed()).isEqualTo("by the script\n");
            assertThat(Files.exists(directory.resolve("made.txt"))).isTrue();
        }

        @Test
        @DisplayName("--root confines the filesystem and every path is read inside it")
        void therootSwitchConfinesTheScript(@TempDir Path directory)
                throws Exception {

            Path inside = directory.resolve("inside");
            Files.createDirectory(inside);
            Files.writeString(inside.resolve("data.txt"), "inside it");
            Files.writeString(inside.resolve("s.r3"),
                    "print read/string %data.txt print mold what-dir\n");

            Ran ran = run(directory, "--root", directory.toString(),
                    "/inside/s.r3");

            assertThat(ran.printed()).isEqualTo("inside it\n%/inside/\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("and a rooted script cannot read above its root")
        void staysBelowItsRoot(@TempDir Path directory)
                throws Exception {

            Path inside = directory.resolve("inside");
            Files.createDirectory(inside);
            Files.writeString(directory.resolve("secret.txt"), "not yours");
            Files.writeString(inside.resolve("peek.r3"),
                    "print mold try [read/string %/../secret.txt]\n");

            Ran ran = run(directory, "--root", inside.toString(), "/peek.r3");

            assertThat(ran.printed()).doesNotContain("not yours");
        }

        @Test
        @DisplayName("a byte order mark at the front is not part of the script")
        void abyteOrderMarkIsNotSource(@TempDir Path directory)
                throws Exception {

            Files.write(directory.resolve("marked.r3"),
                    concatenate(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF},
                            "Rebol [Title: {T}]\nprint {ran anyway}\n"
                                    .getBytes(StandardCharsets.UTF_8)));

            Ran ran = run(directory, directory.resolve("marked.r3").toString());

            assertThat(ran.printed()).isEqualTo("ran anyway\n");
            assertThat(ran.exitStatus()).isZero();
        }

        private static byte[] concatenate(byte[] first, byte[] second) {
            byte[] both = new byte[first.length + second.length];
            System.arraycopy(first, 0, both, 0, first.length);
            System.arraycopy(second, 0, both, first.length, second.length);
            return both;
        }

        @Test
        @DisplayName("-s is accepted and changes nothing, there being no security to lift")
        void thesecuritySwitchIsAccepted(@TempDir Path directory)
                throws Exception {
            writeAScriptSaying(directory, "s.r3", "print {ran}\n");

            Ran ran = run(directory, "-s", directory.resolve("s.r3").toString());

            assertThat(ran.printed()).isEqualTo("ran\n");
            assertThat(ran.exitStatus()).isZero();
        }
    }
}
