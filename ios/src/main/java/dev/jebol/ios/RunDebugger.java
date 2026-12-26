package dev.jebol.ios;

import dev.jebol.application.Extension;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.debug.Debugger;
import dev.jebol.debug.EditorsMessages;
import dev.jebol.debug.FilesOfAppElsewhere;
import dev.jebol.debug.dap.SessionsInApp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

final class RunDebugger implements EditorsMessages {

    private static final String TOP_OF_FILES = "/";

    private final String entry;
    private final NativePause pause;
    private final Debugger debugger;
    private final SessionsInApp sessions;
    private Optional<Interpreter> watched = Optional.empty();
    private boolean isSetUp;

    private RunDebugger(String entry, List<String> namesOfFolder, Path folder, NativePause pause) {
        this.entry = entry;
        this.pause = pause;
        FilesOfAppElsewhere files = new FilesOfAppElsewhere(namesOfFolder, name -> read(folder.resolve(name)));
        this.debugger = new Debugger(files, this);
        this.sessions = new SessionsInApp(NativeBridge::sendToEditor, debugger, files,
                () -> watched.ifPresent(Interpreter::cancel));
        pause.whenPausing(this::takeArrived);
    }

    static Optional<RunDebugger> forThisRun(Optional<CarriedFolder> carried, NativePause pause) {
        return NativeBridge.debugged().flatMap(asked -> carried.map(app -> {
            List<String> named = List.of(asked.split("\n"));
            return new RunDebugger(named.get(0), named.subList(1, named.size()), app.folder(), pause);
        }));
    }

    private static Optional<String> read(Path file) {
        try {
            return Files.isRegularFile(file)
                    ? Optional.of(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))
                    : Optional.empty();
        } catch (IOException unreadable) {
            return Optional.empty();
        }
    }

    Extension breakpointWord() {
        return debugger.breakpointWord();
    }

    ScriptOutcome run(Interpreter interpreter, String source) {
        watched = Optional.of(interpreter);
        debugger.watch(interpreter);
        while (!isSetUp && !NativeBridge.shouldStop()) {
            awaitNext();
        }
        ScriptOutcome outcome = interpreter.runScript(source, TOP_OF_FILES + entry);
        sessions.tellRunEnded(outcome);
        return outcome;
    }

    void print(String text) {
        sessions.tellRunPrinted(text);
        NativeBridge.print(text);
    }

    @Override
    public void awaitNext() {
        if (pause.awaitTold()) {
            takeArrived();
        } else {
            watched.ifPresent(Interpreter::cancel);
        }
    }

    @Override
    public void takeArrived() {
        for (Optional<String> next = NativeBridge.takeTold(); next.isPresent(); next = NativeBridge.takeTold()) {
            take(next.get());
        }
    }

    private void take(String message) {
        if (message.isEmpty()) {
            isSetUp = true;
            return;
        }
        sessions.take(message);
    }
}
