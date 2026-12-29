package dev.jebol.devtools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class AnAppBeingWritten implements AutoCloseable {

    private static final String THE_END_OF_THE_COMMAND = "(the command ended)";
    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Path GRADLES_CLIENT = Path.of(System.getProperty("jebol.gradleClient"));
    private static final Duration PATIENCE = Duration.ofMinutes(2);

    private final Path scratch;
    private final Path directory;
    private final List<String> running;
    private final BlockingQueue<String> said = new LinkedBlockingQueue<>();
    private Process command;

    private AnAppBeingWritten(Path scratch, Path directory, List<String> running) {
        this.scratch = scratch;
        this.directory = directory;
        this.running = running;
    }

    public static AnAppBeingWritten withTheJar(Path scratch, Path directory, TheDevtoolsJar devtools) {
        return new AnAppBeingWritten(scratch, directory, devtools.commandFor("run"));
    }

    public static AnAppBeingWritten fromTheExampleIn(Path scratch) {
        Path directory = TheExampleApp.copiedInto(scratch).directory();
        return new AnAppBeingWritten(scratch, directory, List.of(JAVA, "-jar", GRADLES_CLIENT.toString(),
                "-p", directory.toString(), "--no-daemon", "--console=plain", "runApp"));
    }

    public Path directory() {
        return directory;
    }

    public void save(String name, String contents) throws IOException {
        Path beside = Files.writeString(scratch.resolve("being-saved"), contents);
        Files.move(beside, directory.resolve(name),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public void run(String... options) throws IOException {
        run(Map.of(), options);
    }

    public void run(Map<String, String> environment, String... options) throws IOException {
        List<String> words = new ArrayList<>(running);
        words.addAll(List.of(options));
        ProcessBuilder starting = new ProcessBuilder(words).directory(directory.toFile()).redirectErrorStream(true);
        starting.environment().putAll(environment);
        command = starting.start();
        Thread.ofPlatform().daemon().start(() -> {
            command.inputReader(StandardCharsets.UTF_8).lines().forEach(said::add);
            said.add(THE_END_OF_THE_COMMAND);
        });
    }

    public String waitForLine(String wanted) throws InterruptedException {
        return waitForLine(wanted::equals);
    }

    public String waitForLine(Predicate<String> wanted) throws InterruptedException {
        List<String> before = new ArrayList<>();
        for (String line = nextLine(before); ; line = nextLine(before)) {
            before.add(line);
            if (wanted.test(line)) {
                return line;
            }
            if (line.equals(THE_END_OF_THE_COMMAND)) {
                throw new AssertionError("the command ended after it said " + before);
            }
        }
    }

    private String nextLine(List<String> before) throws InterruptedException {
        String line = said.poll(PATIENCE.toSeconds(), TimeUnit.SECONDS);
        if (line == null) {
            throw new AssertionError("nothing more was said after " + before);
        }
        return line;
    }

    private List<ProcessHandle> listStarted() {
        return Stream.concat(Stream.of(command.toHandle()), command.descendants()).toList();
    }

    public void stopAndSeeThatNothingIsLeft() {
        List<CompletableFuture<ProcessHandle>> ends = listStarted().stream().map(ProcessHandle::onExit).toList();
        command.toHandle().destroy();
        ends.forEach(CompletableFuture::join);
    }

    public List<String> readTheRest() throws InterruptedException {
        List<String> rest = new ArrayList<>();
        for (String line = nextLine(rest); !line.equals(THE_END_OF_THE_COMMAND); line = nextLine(rest)) {
            rest.add(line);
        }
        return rest;
    }

    @Override
    public void close() {
        if (command != null) {
            List<ProcessHandle> started = listStarted();
            List<CompletableFuture<ProcessHandle>> ends = started.stream().map(ProcessHandle::onExit).toList();
            started.forEach(ProcessHandle::destroyForcibly);
            ends.forEach(CompletableFuture::join);
        }
    }
}
