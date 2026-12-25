package org.jebol.ios;

import org.jebol.application.Extension;
import org.jebol.application.Interpreter;
import org.jebol.application.ScriptOutcome;
import org.jebol.debug.Debugger;
import org.jebol.debug.EditorsMessages;
import org.jebol.debug.FilesOfAppElsewhere;
import org.jebol.debug.dap.AppRunningAlready;
import org.jebol.debug.dap.DapSession;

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
    private final FilesOfAppElsewhere files;
    private final Debugger debugger;
    private Optional<Interpreter> watched = Optional.empty();
    private DapSession session;
    private boolean isSetUp;

    private RunDebugger(String entry, List<String> namesOfFolder, Path folder, NativePause pause) {
        this.entry = entry;
        this.pause = pause;
        this.files = new FilesOfAppElsewhere(namesOfFolder, name -> read(folder.resolve(name)));
        this.debugger = new Debugger(files, this);
        this.session = openSession();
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

    private DapSession openSession() {
        return new DapSession(NativeBridge::sendToEditor, debugger, files,
                new AppRunningAlready(() -> watched.ifPresent(Interpreter::cancel)));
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
        session.tellRunEnded(outcome);
        return outcome;
    }

    void print(String text) {
        session.tellRunPrinted(text);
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
        if (session.hasLeft()) {
            session = openSession();
        }
        session.take(message);
    }
}
