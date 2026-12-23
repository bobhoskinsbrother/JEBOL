package org.jebol.application;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.host.ProcessPort;
import org.jebol.domain.host.HostService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jebol.testing.OnEachTarget.elsewhere;
import static org.jebol.testing.OnEachTarget.expected;
import static org.jebol.testing.OnEachTarget.on;
import static org.jebol.testing.TestTarget.DESKTOP_WINDOWS;

class CallNativeTest {

    private static final class Recorded implements ProcessPort {

        private Program asked;
        private byte[] childPrints = new byte[0];
        private byte[] childComplains = new byte[0];
        private Optional<String> refusal = Optional.empty();

        @Override
        public ProgramResult run(Program program) {
            this.asked = program;
            if (refusal.isPresent()) {
                return new ProgramResult(0,
                        program.isWaitedFor() ? Optional.of(0) : Optional.empty(),
                        Optional.empty(), Optional.empty(), refusal);
            }
            return new ProgramResult(4242,
                    program.isWaitedFor() ? Optional.of(3) : Optional.empty(),
                    program.standardOutput() == ProgramOutput.CAPTURED
                            ? Optional.of(childPrints) : Optional.empty(),
                    program.standardError() == ProgramOutput.CAPTURED
                            ? Optional.of(childComplains) : Optional.empty(),
                    Optional.empty());
        }
    }

    private static Interpreter makeAnInterpreterReaching(boolean granted, Recorded port) {
        Bounds bounds = granted
                ? Bounds.standard().grant(HostService.PROCESSES)
                : Bounds.standard();
        return Interpreter.createOn(
                AnInterpreter.standardPorts().withProcesses(port),
                OutputPort.discard(),
                bounds);
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String readTheErrorIdOf(Interpreter interpreter, String source) {
        return answerTo(interpreter,
                "e: try [" + source + "] either error? e [e/id] ['no-error]");
    }

    @Nested
    @DisplayName("the command, in its three forms")
    class TheCommand {

        @Test
        @DisplayName("a block is the program and its arguments, already separated")
        void takesABlockAsItStands() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call [{ls} {-l}]""");
            assertThat(port.asked.command()).containsExactly("ls", "-l");
        }

        @Test
        @DisplayName("a block does not go through a shell")
        void runsABlockWithoutAShell() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call [{ls}]""");
            assertThat(port.asked.isReadByShell()).isFalse();
        }

        @Test
        @DisplayName("a string is one word, and the shell stays opt-in")
        void takesAStringAsOneWordWithoutTheShell() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call {ls -l}""");
            assertThat(port.asked.command()).containsExactly("ls -l");
            assertThat(port.asked.isReadByShell())
                    .as("the C sets the flag from /shell alone; an implicit shell"
                            + " hands every joined command string to metacharacters")
                    .isFalse();
        }

        @Test
        @DisplayName("a file is the program itself, and needs no shell")
        void runsAFileAsTheProgramItself() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call %/bin/ls""");
            assertThat(port.asked.command())
                    .containsExactly(expected(on(DESKTOP_WINDOWS, "\\\\bin\\ls"), elsewhere("/bin/ls")));
            assertThat(port.asked.isReadByShell()).isFalse();
        }

        private static List<String> commandAskedOfWindows(String source) {
            Recorded port = new Recorded();
            answerTo(Interpreter.createOn(
                    AnInterpreter.portsWritingLocalFilesWith('\\').withProcesses(port),
                    OutputPort.discard(),
                    Bounds.standard().grant(HostService.PROCESSES)), source);
            return port.asked.command();
        }

        @Test
        @DisplayName("on Windows a file is handed over as Windows writes it, in a block or alone, and a string is left as it is")
        void writesAFileAsWindowsDoes() {
            assertThat(commandAskedOfWindows("""
                    file: %/C/tools/run.cmd call [:file %a/b.r3 {%/c/d}]"""))
                    .containsExactly("C:\\tools\\run.cmd", "a\\b.r3", "%/c/d");
            assertThat(commandAskedOfWindows("""
                    call %/C/tools/run.cmd""")).containsExactly("C:\\tools\\run.cmd");
        }

        @Test
        @DisplayName("on Windows a file alone whose name has a space in it is quoted, so it is one program and no arguments")
        void quotesALoneFileWithASpace() {
            assertThat(commandAskedOfWindows("""
                    call %/C/My%20tools/run.cmd""")).containsExactly('"' + "C:\\My tools\\run.cmd" + '"');
            assertThat(commandAskedOfWindows("""
                    call [%"/C/My tools/run.cmd"]""")).containsExactly('"' + "C:\\My tools\\run.cmd" + '"');
        }

        @Test
        @DisplayName("/SHELL makes a block go through the shell too")
        void usesTheShellWhenAskedFor() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call/shell [{ls}]""");
            assertThat(port.asked.isReadByShell()).isTrue();
        }

        @Test
        @DisplayName("each type of block item becomes text its own way")
        void turnsEachBlockItemIntoText() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    prog: {resolved} call [:prog %f.txt {plain} bare]""");
            assertThat(port.asked.command())
                    .containsExactly("resolved", "f.txt", "plain", "bare");
        }

        @Test
        @DisplayName("an empty block raises too-short")
        void raisesTooShortForAnEmptyBlock() {
            assertThat(readTheErrorIdOf(makeAnInterpreterReaching(true, new Recorded()), """
                    call []""")).isEqualTo("too-short");
        }

        @Test
        @DisplayName("a number in the block raises invalid-arg")
        void raisesForANumberInTheBlock() {
            assertThat(readTheErrorIdOf(makeAnInterpreterReaching(true, new Recorded()), """
                    call [1]""")).isEqualTo("invalid-arg");
        }
    }

    @Nested
    @DisplayName("feeding the child's input")
    class FeedingInput {

        @Test
        @DisplayName("a string pipes its UTF-8 bytes, and implies waiting")
        void pipesAStringsBytes() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call/input [{x}] {héllo}""");
            assertThat(port.asked.standardInput()).isEqualTo(
                    ProcessPort.ProgramInput.SUPPLIED_BYTES);
            assertThat(port.asked.inputBytes().orElseThrow())
                    .isEqualTo("héllo".getBytes(StandardCharsets.UTF_8));
            assertThat(port.asked.isWaitedFor()).isTrue();
        }

        @Test
        @DisplayName("a binary pipes its bytes exactly, and implies waiting")
        void pipesABinarysBytes() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call/input [{x}] #{00FF}""");
            assertThat(port.asked.inputBytes().orElseThrow())
                    .containsExactly(0x00, (byte) 0xFF);
            assertThat(port.asked.isWaitedFor()).isTrue();
        }

        @Test
        @DisplayName("none closes the input, and does not imply waiting")
        void closesTheInputForNone() {
            Recorded port = new Recorded();
            String answer = answerTo(makeAnInterpreterReaching(true, port), """
                    call/input [{x}] none""");
            assertThat(port.asked.standardInput()).isEqualTo(
                    ProcessPort.ProgramInput.NOTHING_AT_ALL);
            assertThat(port.asked.isWaitedFor()).isFalse();
            assertThat(answer).isEqualTo("4242");
        }

        @Test
        @DisplayName("a file names what feeds the input, and does not imply waiting")
        void feedsTheInputFromAFile() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call/input [{x}] %in.txt""");
            assertThat(port.asked.standardInput()).isEqualTo(
                    ProcessPort.ProgramInput.FILE_CONTENTS);
            assertThat(port.asked.inputFile().orElseThrow()).isEqualTo("in.txt");
            assertThat(port.asked.isWaitedFor()).isFalse();
        }

        @Test
        @DisplayName("a redirect file resolves where READ would resolve it")
        void resolvesARedirectFileUnderTheFilePort(
                @TempDir java.nio.file.Path directory) {
            Recorded port = new Recorded();
            Interpreter interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts()
                            .withProcesses(port)
                            .withFiles(FileSystemPort.rootFileSystem(directory)),
                    OutputPort.discard(),
                    Bounds.standard().grant(HostService.PROCESSES));
            answerTo(interpreter, """
                    call/input/output [{x}] %in.txt %out.txt""");
            assertThat(port.asked.inputFile().orElseThrow())
                    .isEqualTo(directory.resolve("in.txt").toString());
            assertThat(port.asked.outputFile().orElseThrow())
                    .isEqualTo(directory.resolve("out.txt").toString());
        }

        @Test
        @DisplayName("and the child starts where the script is standing, not where the JVM is")
        void thechildStartsWhereTheScriptIsStanding(
                @TempDir java.nio.file.Path directory) throws java.io.IOException {
            java.nio.file.Files.createDirectory(directory.resolve("sub"));
            Recorded port = new Recorded();
            Interpreter interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts()
                            .withProcesses(port)
                            .withFiles(FileSystemPort.rootFileSystem(directory)),
                    OutputPort.discard(),
                    Bounds.standard()
                            .grant(HostService.PROCESSES)
                            .grant(HostService.WORKING_DIRECTORY));

            answerTo(interpreter, """
                    call [{ls}]""");
            assertThat(port.asked.workingDirectory().orElseThrow())
                    .isEqualTo(directory.toString());

            answerTo(interpreter, """
                    change-dir %sub/ call [{ls}]""");
            assertThat(port.asked.workingDirectory().orElseThrow())
                    .isEqualTo(directory.resolve("sub").toString());
        }

        @Test
        @DisplayName("and a script given no filesystem is standing nowhere, so nor is the child")
        void hasNoDirectoryWithoutAFilesystem() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call [{ls}]""");
            assertThat(port.asked.workingDirectory()).isEmpty();
        }

        @Test
        @DisplayName("an unnamed input is the host's own")
        void usesTheHostsOwnForAnUnnamedInput() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call [{x}]""");
            assertThat(port.asked.standardInput()).isEqualTo(
                    ProcessPort.ProgramInput.HOSTS_OWN);
        }

        @Test
        @DisplayName("a number is refused as an input")
        void refusesANumberAsAnInput() {
            assertThat(readTheErrorIdOf(makeAnInterpreterReaching(true, new Recorded()), """
                    call/input [{x}] 5""")).isEqualTo("expect-arg");
        }
    }

    @Nested
    @DisplayName("routing the child's output and error streams")
    class RoutingOutput {

        @Test
        @DisplayName("a string buffer captures by appending, and implies waiting")
        void capturesIntoAStringBufferByAppending() {
            Recorded port = new Recorded();
            port.childPrints = "printed".getBytes(StandardCharsets.UTF_8);
            Interpreter interpreter = makeAnInterpreterReaching(true, port);
            String answer = answerTo(interpreter, """
                    buf: copy {old} call/output [{x}] buf buf""");
            assertThat(answer).isEqualTo("\"oldprinted\"");
            assertThat(port.asked.isWaitedFor()).isTrue();
            assertThat(port.asked.standardOutput()).isEqualTo(
                    ProcessPort.ProgramOutput.CAPTURED);
        }

        @Test
        @DisplayName("captured text crosses back as UTF-8")
        void bringsCapturedTextBackAsUtf8() {
            Recorded port = new Recorded();
            port.childPrints = "é".getBytes(StandardCharsets.UTF_8);
            assertThat(answerTo(makeAnInterpreterReaching(true, port), """
                    buf: copy {} call/output [{x}] buf buf = {é}"""))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a binary buffer captures the bytes exactly")
        void capturesTheBytesIntoABinaryBuffer() {
            Recorded port = new Recorded();
            port.childPrints = new byte[] {0x01, (byte) 0xFF};
            assertThat(answerTo(makeAnInterpreterReaching(true, port), """
                    buf: copy #{} call/output [{x}] buf buf"""))
                    .isEqualTo("#{01FF}");
        }

        @Test
        @DisplayName("output and error capture into two buffers at once")
        void capturesOutputAndErrorTogether() {
            Recorded port = new Recorded();
            port.childPrints = "out".getBytes(StandardCharsets.UTF_8);
            port.childComplains = "err".getBytes(StandardCharsets.UTF_8);
            assertThat(answerTo(makeAnInterpreterReaching(true, port), """
                    o: copy {} e: copy {} call/output/error [{x}] o e reduce [o e]"""))
                    .isEqualTo("[\"out\" \"err\"]");
        }

        @Test
        @DisplayName("a file routes the output without waiting")
        void routesTheOutputToAFileWithoutWaiting() {
            Recorded port = new Recorded();
            String answer = answerTo(makeAnInterpreterReaching(true, port), """
                    call/output [{x}] %out.txt""");
            assertThat(port.asked.standardOutput()).isEqualTo(
                    ProcessPort.ProgramOutput.INTO_FILE);
            assertThat(port.asked.outputFile().orElseThrow()).isEqualTo("out.txt");
            assertThat(port.asked.isWaitedFor()).isFalse();
            assertThat(answer).isEqualTo("4242");
        }

        @Test
        @DisplayName("none discards the stream")
        void discardsTheStreamForNone() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call/error [{x}] none""");
            assertThat(port.asked.standardError()).isEqualTo(
                    ProcessPort.ProgramOutput.DISCARDED);
        }

        @Test
        @DisplayName("unnamed streams are the host's own")
        void usesTheHostsOwnForUnnamedStreams() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call [{x}]""");
            assertThat(port.asked.standardOutput()).isEqualTo(
                    ProcessPort.ProgramOutput.HOSTS_OWN);
            assertThat(port.asked.standardError()).isEqualTo(
                    ProcessPort.ProgramOutput.HOSTS_OWN);
        }

        @Test
        @DisplayName("/CONSOLE attaches the child to the host's console")
        void attachesTheChildToTheConsole() {
            Recorded port = new Recorded();
            answerTo(makeAnInterpreterReaching(true, port), """
                    call/console [{x}]""");
            assertThat(port.asked.attachedToHostsConsole()).isTrue();
        }
    }

    @Nested
    @DisplayName("the answer")
    class TheAnswer {

        @Test
        @DisplayName("without /WAIT the answer is the number of the new process")
        void answersTheNumberWhenNotWaiting() {
            assertThat(answerTo(makeAnInterpreterReaching(true, new Recorded()), """
                    call [{ls}]""")).isEqualTo("4242");
        }

        @Test
        @DisplayName("/WAIT answers the exit code")
        void answersTheCodeWhenWaiting() {
            assertThat(answerTo(makeAnInterpreterReaching(true, new Recorded()), """
                    call/wait [{ls}]""")).isEqualTo("3");
        }

        @Test
        @DisplayName("/INFO without waiting answers an object holding the number alone")
        void infoWithoutWaitingHoldsTheNumberAlone() {
            Interpreter interpreter = makeAnInterpreterReaching(true, new Recorded());
            assertThat(answerTo(interpreter, """
                    o: call/info [{x}] mold words-of o"""))
                    .isEqualTo("\"[id]\"");
            assertThat(answerTo(interpreter, "o/id")).isEqualTo("4242");
        }

        @Test
        @DisplayName("/INFO with /WAIT adds the exit code")
        void infoWithWaitingAddsTheExitCode() {
            Interpreter interpreter = makeAnInterpreterReaching(true, new Recorded());
            assertThat(answerTo(interpreter, """
                    o: call/info/wait [{x}] reduce [o/id o/exit-code]"""))
                    .isEqualTo("[4242 3]");
        }

        @Test
        @DisplayName("/INFO carries a refusal to start as a field, not an error")
        void infoCarriesTheRefusal() {
            Recorded port = new Recorded();
            port.refusal = Optional.of("no such program");
            assertThat(answerTo(makeAnInterpreterReaching(true, port), """
                    o: call/info [{x}] o/error"""))
                    .isEqualTo("\"no such program\"");
        }

        @Test
        @DisplayName("without /INFO a refusal to start raises call-fail")
        void raisesARefusalWithoutInfo() {
            Recorded port = new Recorded();
            port.refusal = Optional.of("no such program");
            assertThat(readTheErrorIdOf(makeAnInterpreterReaching(true, port), """
                    call [{x}]""")).isEqualTo("call-fail");
        }

        @Test
        @DisplayName("a port that waited yet answers no exit code is an error, not a throw")
        void raisesAnErrorNotAThrowForABrokenPort() {
            ProcessPort broken = program -> new ProcessPort.ProgramResult(
                    1, Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty());
            Interpreter interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts().withProcesses(broken),
                    OutputPort.discard(),
                    Bounds.standard().grant(HostService.PROCESSES));
            assertThat(readTheErrorIdOf(interpreter, """
                    call/wait [{x}]""")).isEqualTo("call-fail");
        }
    }

    @Test
    @DisplayName("without the grant CALL is refused")
    void needsTheGrant() {
        assertThat(readTheErrorIdOf(makeAnInterpreterReaching(false, new Recorded()), """
                call [{ls}]""")).isEqualTo("no-service");
    }

    @Test
    @DisplayName("with the grant and no port, CALL still fails")
    void needsAPortToo() {
        Interpreter interpreter = AnInterpreter.withBounds(
                Bounds.standard().grant(HostService.PROCESSES));
        assertThat(readTheErrorIdOf(interpreter, """
                call [{ls}]""")).isEqualTo("no-port");
    }
}
