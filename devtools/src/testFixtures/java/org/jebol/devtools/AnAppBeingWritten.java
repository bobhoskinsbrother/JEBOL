package org.jebol.devtools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class AnAppBeingWritten implements AutoCloseable {

    private static final String THE_END_OF_THE_BUILD = "(the build ended)";
    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Path GRADLES_CLIENT = Path.of("gradle", "wrapper", "gradle-wrapper.jar").toAbsolutePath();
    private static final Duration PATIENCE = Duration.ofMinutes(2);

    private final Path scratch;
    private final Path directory;
    private final BlockingQueue<String> said = new LinkedBlockingQueue<>();
    private Process build;

    private AnAppBeingWritten(Path scratch, Path directory) {
        this.scratch = scratch;
        this.directory = directory;
    }

    public static AnAppBeingWritten in(Path scratch, Path directory) {
        return new AnAppBeingWritten(scratch, directory);
    }

    public static AnAppBeingWritten fromTheExampleIn(Path scratch) {
        return new AnAppBeingWritten(scratch, TheExampleApp.copiedInto(scratch).directory());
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
        List<String> command = new ArrayList<>(List.of(JAVA, "-jar", GRADLES_CLIENT.toString(),
                "-p", directory.toString(), "--no-daemon", "--console=plain", "runApp"));
        command.addAll(List.of(options));
        build = new ProcessBuilder(command).redirectErrorStream(true).start();
        Thread.ofPlatform().daemon().start(() -> {
            build.inputReader(StandardCharsets.UTF_8).lines().forEach(said::add);
            said.add(THE_END_OF_THE_BUILD);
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
            if (line.equals(THE_END_OF_THE_BUILD)) {
                throw new AssertionError("the build ended after it said " + before);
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

    public void stopAndSeeThatNothingIsLeft() {
        List<ProcessHandle> started = Stream.concat(Stream.of(build.toHandle()), build.descendants()).toList();
        build.destroy();
        started.forEach(each -> each.onExit().join());
    }

    @Override
    public void close() {
        if (build != null) {
            build.descendants().forEach(ProcessHandle::destroyForcibly);
            build.destroyForcibly();
        }
    }
}
