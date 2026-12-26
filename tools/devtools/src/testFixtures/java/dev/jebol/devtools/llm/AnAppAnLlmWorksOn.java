package dev.jebol.devtools.llm;

import dev.jebol.devtools.TheDevtoolsJar;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public final class AnAppAnLlmWorksOn implements AutoCloseable {

    public static final String IDENTITY = "dev.jebol.example.counting";

    private final Path scratch;
    private final Path folder;
    private final Process server;
    private final AnLlmsProgram llm;

    private AnAppAnLlmWorksOn(Path scratch, Path folder, Process server) {
        this.scratch = scratch;
        this.folder = folder;
        this.server = server;
        this.llm = new AnLlmsProgram(server.getOutputStream(), server.getInputStream());
    }

    public static AnAppAnLlmWorksOn madeIn(Path scratch, String platform, String script) throws Exception {
        TheDevtoolsJar devtools = TheDevtoolsJar.aloneIn(scratch.resolve("jar"));
        devtools.run(scratch, "new", "counting", platform, "--id", IDENTITY);
        Path folder = scratch.resolve("counting");
        save(scratch, folder.resolve("main.reb"), script);
        return new AnAppAnLlmWorksOn(scratch, folder,
                new ProcessBuilder(devtools.commandFor("mcp")).directory(folder.toFile())
                        .redirectError(scratch.resolve("server.log").toFile()).start());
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
        llm.assertOnlyMessagesWereWritten();
        assertThat(started).noneMatch(ProcessHandle::isAlive);
        assertThat(server.exitValue()).isZero();
        assertThat(scratch.resolve("server.log")).isEmptyFile();
    }
}
