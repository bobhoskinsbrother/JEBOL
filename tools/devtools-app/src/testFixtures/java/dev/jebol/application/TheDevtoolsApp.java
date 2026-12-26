package dev.jebol.application;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.adapter.host.MachineFiles;
import dev.jebol.adapter.host.ProcessEnvironment;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.stream.Stream;

final class TheDevtoolsApp {

    private static final Path SOURCE = Path.of(System.getProperty("jebol.devtoolsApp"));

    private final Interpreter interpreter;

    private TheDevtoolsApp(Interpreter interpreter) {
        this.interpreter = interpreter;
    }

    static TheDevtoolsApp copiedInto(Path folder) {
        copyScripts(folder);
        return start(FileSystemPort.rootFileSystem(folder));
    }

    static TheDevtoolsApp copiedIntoOnTheWholeMachine(Path folder) {
        copyScripts(folder);
        TheDevtoolsApp app = start(MachineFiles.openEveryFile());
        app.answerTo("""
                change-dir dirize to-rebol-file {%s}
                system/options/data: join what-dir %%data/
                """.formatted(folder));
        return app;
    }

    private static TheDevtoolsApp start(FilePort files) {
        Bounds everything = Bounds.standard().withTimeLimit(Duration.ofSeconds(110));
        for (HostService service : HostService.values()) {
            everything = everything.grant(service);
        }
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withScreen(RecordingScreen.measure(1600, 1100))
                        .withEnvironment(new ProcessEnvironment())
                        .withFiles(files)
                        .withProcesses(PlatformUnderTest.current().processes())
                        .withNetwork(AnInterpreter.socket()),
                OutputPort.discard(),
                everything);
        TheDevtoolsApp app = new TheDevtoolsApp(interpreter);
        app.answerTo("""
                asked-of-user: copy []
                """);
        return app;
    }

    private static void copyScripts(Path folder) {
        try (Stream<Path> scripts = Files.list(SOURCE)) {
            for (Path script : scripts.filter(Files::isRegularFile).toList()) {
                Files.copy(script, folder.resolve(script.getFileName().toString()));
            }
        } catch (IOException uncopied) {
            throw new UncheckedIOException(uncopied);
        }
    }

    TheDevtoolsApp load(String script) {
        answerTo("do %" + script);
        return this;
    }

    TheDevtoolsApp openWindow() {
        return openWindow("none");
    }

    TheDevtoolsApp openWindow(String tools) {
        load("window.reb");
        answerTo("""
                tell-user: func [text [string!]] [append asked-of-user text]
                open-window %s
                """.formatted(tools));
        return this;
    }

    void waitUntil(String condition) {
        answerTo("until [take-turn  true? all [" + condition + "]]");
    }

    String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        String answer = interpreter.display(interpreter.run(source));
        if (answer.startsWith("make error!") || answer.startsWith("** ")) {
            throw new AssertionError(source + " was refused: " + answer);
        }
        return answer;
    }
}
