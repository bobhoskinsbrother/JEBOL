package dev.jebol.adapter.host;

import dev.jebol.adapter.host.TerminalLending.StreamsInstead;
import dev.jebol.domain.host.MachinePort;
import dev.jebol.domain.host.ProcessPort;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.regex.Pattern;

public final class JavaProcess implements ProcessPort {

    private static final Pattern WHOLE_NUMBER_ID_PRINTS = Pattern.compile("\\d+");

    private static final int TERMINATE = 15;

    private static final int KILL = 9;

    private final MachinePort machine = new JavaMachine();

    private final TerminalLending lending;
    private final StartedPrograms programs;

    public JavaProcess() {
        this(TerminalLending.none());
    }

    public JavaProcess(TerminalLending lending) {
        this(lending, new StartedPrograms());
    }

    public JavaProcess(TerminalLending lending, StartedPrograms programs) {
        this.lending = lending;
        this.programs = programs;
    }

    @Override
    public boolean isRunning(long processNumber) {
        return ProcessHandle.of(processNumber).isPresent() || isListedByMachine(processNumber);
    }

    private static boolean isListedByMachine(long processNumber) {
        return ProcessHandle.allProcesses().anyMatch(listed -> listed.pid() == processNumber);
    }

    @Override
    public boolean end(long processNumber, int signal) {
        return switch (signal) {
            case TERMINATE -> ProcessHandle.of(processNumber).map(ProcessHandle::destroy).orElse(false);
            case KILL -> ProcessHandle.of(processNumber).map(ProcessHandle::destroyForcibly).orElse(false);
            default -> sendThroughShell(processNumber, signal);
        };
    }

    @Override
    public boolean hasSignal(int signal) {
        return signal == TERMINATE || signal == KILL || !isWindows();
    }

    private static boolean sendThroughShell(long processNumber, int signal) {
        try {
            return new ProcessBuilder("/bin/sh", "-c", "kill -" + signal + " " + processNumber)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start().onExit().join().exitValue() == 0;
        } catch (IOException unstarted) {
            return false;
        }
    }

    @Override
    public ProgramResult run(Program program) {
        return program.isWaitedFor() ? lending.lendDuring(() -> startAndRun(program)) : startAndRun(program);
    }

    private ProgramResult startAndRun(Program program) {
        Optional<String> refused = ShellCommands.findRefusal(
                program.command(), program.isReadByShell(), isWindows());
        return refused.isPresent()
                ? new ProgramResult(0, Optional.empty(), Optional.empty(), Optional.empty(), refused)
                : startProcess(program);
    }

    private ProgramResult startProcess(Program program) {
        ProcessBuilder builder = buildProcess(program);
        Process child;
        try {
            child = builder.start();
        } catch (IOException refused) {
            return new ProgramResult(0, Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.of(parseException(refused)));
        }
        programs.add(child.toHandle());
        Thread feeding = DaemonThreads.start("jebol-feeding-a-program",
                () -> writeBytesAndCloseStdin(program, child));
        if (!program.isWaitedFor()) {
            showWhileItRuns(program, child);
            return new ProgramResult(child.pid(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty());
        }
        return waitFor(program, child, feeding);
    }

    private void showWhileItRuns(Program program, Process child) {
        findStreamInstead(program.standardOutput(), StreamsInstead::output).ifPresent(shown ->
                DaemonThreads.start("jebol-showing-a-program", () -> shown.show(child.getInputStream())));
        findStreamInstead(program.standardError(), StreamsInstead::errors).ifPresent(shown ->
                DaemonThreads.start("jebol-showing-a-program", () -> shown.show(child.getErrorStream())));
    }

    private Optional<ShownOutput> findStreamInstead(ProgramOutput route,
                                                    Function<StreamsInstead, ShownOutput> choose) {
        return route == ProgramOutput.HOSTS_OWN ? lending.streamsInstead().map(choose) : Optional.empty();
    }

    private String parseException(IOException exception) {
        return ProgramFailures.reasonIn(Optional.ofNullable(exception.getMessage()).orElse(""),
                File.separatorChar == '\\');
    }

    private ProgramResult waitFor(Program program, Process child, Thread feeding) {
        AtomicReference<byte[]> errors = new AtomicReference<>();
        Thread draining = DaemonThreads.start("jebol-draining-a-program", () -> errors.set(
                drain(child.getErrorStream(), program.standardError(), StreamsInstead::errors)
                        .orElse(null)));
        Optional<byte[]> output = drain(
                child.getInputStream(), program.standardOutput(), StreamsInstead::output);
        try {
            int exitCode = child.waitFor();
            feeding.join();
            draining.join();
            awaitShown();
            return new ProgramResult(child.pid(), Optional.of(exitCode),
                    output, Optional.ofNullable(errors.get()), Optional.empty());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return new ProgramResult(child.pid(), Optional.empty(), output,
                    Optional.ofNullable(errors.get()),
                    Optional.of("waiting for the program was stopped"));
        }
    }

    private void awaitShown() throws InterruptedException {
        Optional<StreamsInstead> instead = lending.streamsInstead();
        if (instead.isPresent()) {
            instead.get().awaitShown();
        }
    }

    private ProcessBuilder buildProcess(Program program) {
        ProcessBuilder builder = new ProcessBuilder(asShellCommand(program.command(), program.isReadByShell()));
        builder.redirectInput(chooseInput(program));
        builder.redirectOutput(chooseOutput(
                program.standardOutput(), program.outputFile(), StreamsInstead::output));
        builder.redirectError(chooseOutput(
                program.standardError(), program.errorFile(), StreamsInstead::errors));
        putAllProgramEnvironment(builder, program);
        startInWorkingDirectory(builder, program);
        return builder;
    }

    private void startInWorkingDirectory(ProcessBuilder builder, Program program) {
        program.workingDirectory()
                .map(File::new)
                .filter(File::isDirectory)
                .ifPresent(builder::directory);
    }

    private void putAllProgramEnvironment(ProcessBuilder builder, Program program) {
        if (program.environment().isEmpty()) {
            return;
        }
        builder.environment().clear();
        builder.environment().putAll(program.environment());
    }

    private ProcessBuilder.Redirect chooseInput(Program program) {
        return switch (program.standardInput()) {
            case HOSTS_OWN -> lending.streamsInstead().isPresent()
                    ? ProcessBuilder.Redirect.PIPE
                    : ProcessBuilder.Redirect.INHERIT;
            case FILE_CONTENTS -> ProcessBuilder.Redirect.from(
                    new File(program.inputFile().orElseThrow()));
            case SUPPLIED_BYTES, NOTHING_AT_ALL -> ProcessBuilder.Redirect.PIPE;
        };
    }

    private ProcessBuilder.Redirect chooseOutput(ProgramOutput route, Optional<String> file,
                                                 Function<StreamsInstead, ShownOutput> choose) {
        return switch (route) {
            case HOSTS_OWN -> lending.streamsInstead().map(choose).map(ShownOutput::redirect)
                    .orElse(ProcessBuilder.Redirect.INHERIT);
            case INTO_FILE -> ProcessBuilder.Redirect.to(
                    new File(file.orElseThrow()));
            case DISCARDED -> ProcessBuilder.Redirect.DISCARD;
            case CAPTURED -> ProcessBuilder.Redirect.PIPE;
        };
    }

    private void writeBytesAndCloseStdin(Program program, Process child) {
        if (program.standardInput() == ProgramInput.FILE_CONTENTS
                || program.standardInput() == ProgramInput.HOSTS_OWN && lending.streamsInstead().isEmpty()) {
            return;
        }
        try (OutputStream stdin = child.getOutputStream()) {
            if (program.inputBytes().isPresent()) {
                stdin.write(program.inputBytes().orElseThrow());
            }
        } catch (IOException ignored) {
        }
    }

    private Optional<byte[]> drain(InputStream input, ProgramOutput output,
                                   Function<StreamsInstead, ShownOutput> choose) {
        if (output != ProgramOutput.CAPTURED) {
            findStreamInstead(output, choose).ifPresent(shown -> shown.show(input));
            return Optional.empty();
        }
        try (input) {
            return Optional.of(input.readAllBytes());
        } catch (IOException unreadable) {
            return Optional.of(new byte[0]);
        }
    }

    private List<String> asShellCommand(List<String> command, boolean throughShell) {
        return ShellCommands.asShellCommand(command, throughShell, isWindows());
    }

    private boolean isWindows() {
        return machine.operatingSystem().equals("Windows");
    }

    @Override
    public OptionalLong identify(WhoProcessRunsAs asked) {
        List<String> question = switch (asked) {
            case REAL_USER -> List.of("id", "-ru");
            case EFFECTIVE_USER -> List.of("id", "-u");
            case REAL_GROUP -> List.of("id", "-rg");
            case EFFECTIVE_GROUP -> List.of("id", "-g");
        };
        try {
            return askProcessId(new ProcessBuilder(question)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start());
        } catch (IOException noIdOnThisMachine) {
            return OptionalLong.empty();
        }
    }

    private OptionalLong askProcessId(Process asking) throws IOException {
        String answered = new String(asking.getInputStream().readAllBytes(),
                StandardCharsets.US_ASCII).strip();
        if (!waitForCleanExit(asking) || !WHOLE_NUMBER_ID_PRINTS.matcher(answered).matches()) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(Long.parseLong(answered));
    }

    private boolean waitForCleanExit(Process process) {
        try {
            return process.waitFor() == 0;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
