package dev.jebol.application;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.adapter.host.MachineFiles;
import dev.jebol.adapter.host.ProcessEnvironment;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.ScreenPort;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.stream.Stream;

final class TheDevtoolsApp {

    private static final Path SOURCE = Path.of(System.getProperty("jebol.devtoolsApp"));

    private final Interpreter interpreter;
    private String beforeOpening = "";

    private TheDevtoolsApp(Interpreter interpreter) {
        this.interpreter = interpreter;
    }

    static TheDevtoolsApp copiedInto(Path folder) {
        return copiedInto(folder, RecordingScreen.measure(1600, 1100));
    }

    static TheDevtoolsApp copiedInto(Path folder, ScreenPort screen) {
        copyScripts(folder);
        return start(FileSystemPort.rootFileSystem(folder), screen);
    }

    static TheDevtoolsApp copiedIntoOnTheWholeMachine(Path folder) {
        copyScripts(folder);
        TheDevtoolsApp app = start(MachineFiles.openEveryFile(), RecordingScreen.measure(1600, 1100));
        app.answerTo("""
                change-dir dirize to-rebol-file {%s}
                system/options/data: join what-dir %%data/
                """.formatted(folder));
        return app;
    }

    private static TheDevtoolsApp start(FilePort files, ScreenPort screen) {
        Bounds everything = Bounds.standard().withTimeLimit(Duration.ofSeconds(110));
        for (HostService service : HostService.values()) {
            everything = everything.grant(service);
        }
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withScreen(screen)
                        .withImages(PlatformUnderTest.current().images())
                        .withEnvironment(new ProcessEnvironment())
                        .withFiles(files)
                        .withProcesses(PlatformUnderTest.current().processes())
                        .withNetwork(AnInterpreter.socket()),
                OutputPort.discard(),
                everything);
        return new TheDevtoolsApp(interpreter);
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

    TheDevtoolsApp beforeOpening(String source) {
        beforeOpening = source;
        return this;
    }

    TheDevtoolsApp openWindow() {
        return openWindow("none");
    }

    TheDevtoolsApp openWindow(String tools) {
        load("service.reb");
        return openWindowOnItsService(tools, false);
    }

    TheDevtoolsApp openWindowAgain() {
        answerTo("unview workbench/window  service/disconnect window-client");
        return openWindowOnItsService("none", true);
    }

    private TheDevtoolsApp openWindowOnItsService(String tools, boolean reopen) {
        load("window.reb");
        answerTo(beforeOpening);
        answerTo("""
                owner-link/lost?: false
                window-client: service/connect "Window" 'all func [message] [append/only owner-link/heard message]
                owner-link/send: func [request] [
                    service/take-message window-client messages/write-message request
                    true
                ]
                settle: does [owner-link/deliver :receive-message]
                workbench/reopen-recent?: %s
                open-window %s none
                commands/tools: workbench/tools
                settle
                """.formatted(reopen, tools));
        return this;
    }

    void waitUntil(String condition) {
        answerTo("until [take-turn  if value? 'window-client [commands/poll  service/watch-files]  true? all ["
                + condition + "]]");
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
