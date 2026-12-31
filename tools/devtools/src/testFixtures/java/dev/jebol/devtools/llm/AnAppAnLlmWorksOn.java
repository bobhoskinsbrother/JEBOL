package dev.jebol.devtools.llm;

import dev.jebol.devtools.TheDevtoolsJar;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

public final class AnAppAnLlmWorksOn implements AutoCloseable {

    public static final String IDENTITY = "dev.jebol.example.counting";

    private final Path scratch;
    private final Path folder;
    private final Process server;
    private final TheDevtoolsJar devtools;
    private final AnLlmsProgram llm;

    private AnAppAnLlmWorksOn(Path scratch, Path folder, Process server, TheDevtoolsJar devtools) {
        this.scratch = scratch;
        this.folder = folder;
        this.server = server;
        this.devtools = devtools;
        this.llm = new AnLlmsProgram(server.getOutputStream(), server.getInputStream());
    }

    public static AnAppAnLlmWorksOn madeIn(Path scratch, String platform, String script) throws Exception {
        TheDevtoolsJar devtools = TheDevtoolsJar.aloneIn(scratch.resolve("jar"));
        devtools.run(scratch, "new", "counting", platform, "--id", IDENTITY);
        Path folder = scratch.resolve("counting");
        save(scratch, folder.resolve("main.reb"), script);
        ProcessBuilder starting = new ProcessBuilder(devtools.commandFor("mcp")).directory(folder.toFile())
                .redirectError(scratch.resolve("server.log").toFile());
        return new AnAppAnLlmWorksOn(scratch, folder, withTestHome(starting, scratch).start(), devtools);
    }

    private static Path testHome(Path scratch) {
        return scratch.resolve("home").resolve("Library/Application Support");
    }

    private static ProcessBuilder withTestHome(ProcessBuilder starting, Path scratch) throws IOException {
        String data = Files.createDirectories(testHome(scratch)).toString();
        starting.environment().put("HOME", scratch.resolve("home").toString());
        starting.environment().put("APPDATA", data);
        starting.environment().put("XDG_DATA_HOME", data);
        return starting;
    }

    public Process start(String... words) throws IOException {
        return withTestHome(new ProcessBuilder(devtools.commandFor(words)).directory(folder.toFile())
                .redirectErrorStream(true), scratch).start();
    }

    public String ask(String... words) throws IOException, InterruptedException {
        Process command = start(words);
        try {
            assertThat(command.waitFor(40, TimeUnit.SECONDS)).isTrue();
            return new String(command.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        } finally {
            command.destroyForcibly();
        }
    }

    public String describeService() {
        Path data = testHome(scratch).resolve("dev.jebol.devtools");
        return "the service's log: " + readIfThere(data.resolve("service.log"))
                + "\nits connection file is " + (Files.exists(data.resolve("service/connection.reb")) ? "there" : "gone");
    }

    private static String readIfThere(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException unread) {
            return unread.toString();
        }
    }

    public AnLlmsProgram llm() {
        return llm;
    }

    public Path folder() {
        return folder;
    }

    public void save(String name, String contents) throws IOException {
        save(scratch, folder.resolve(name), contents);
    }

    private static void save(Path scratch, Path file, String contents) throws IOException {
        Path beside = Files.writeString(scratch.resolve("being-saved"), contents);
        Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    @Override
    public void close() throws IOException {
        List<ProcessHandle> started = server.descendants().toList();
        llm.close();
        server.onExit().join();
        Path connection = testHome(scratch).resolve("dev.jebol.devtools/service/connection.reb");
        if (Files.isRegularFile(connection)) {
            try {
                assertThat(ask("stop-service", "--rebol")).contains("succeeded");
                awaitServiceExit(connection.getParent().getParent().resolve("service.log"));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted while stopping the test service", stopped);
            }
        }
        llm.assertOnlyMessagesWereWritten();
        assertThat(started).noneMatch(ProcessHandle::isAlive);
        assertThat(server.exitValue()).isZero();
        assertThat(scratch.resolve("server.log")).isEmptyFile();
    }

    private static void awaitServiceExit(Path log) throws IOException, InterruptedException {
        // The shutdown reply arrives before Windows releases the service's log file.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (true) {
            try {
                Files.move(log, log.resolveSibling("stopped-service.log"));
                return;
            } catch (FileSystemException stillOpen) {
                if (!Files.isRegularFile(log) || System.nanoTime() >= deadline) {
                    throw stillOpen;
                }
                Thread.sleep(50);
            }
        }
    }
}
