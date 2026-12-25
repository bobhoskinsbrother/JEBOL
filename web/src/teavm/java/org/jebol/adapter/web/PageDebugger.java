package org.jebol.adapter.web;

import org.jebol.application.Extension;
import org.jebol.application.Interpreter;
import org.jebol.application.ScriptOutcome;
import org.jebol.debug.Debugger;
import org.jebol.debug.EditorsMessages;
import org.jebol.debug.FilesOfAppElsewhere;
import org.jebol.debug.dap.AppRunningAlready;
import org.jebol.debug.dap.DapSession;
import org.teavm.jso.JSBody;
import org.teavm.jso.core.JSPromise;
import org.teavm.jso.function.JSConsumer;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.Queue;

final class PageDebugger implements EditorsMessages {

    private static final String DEBUGGED = "debugged=";
    private static final String TAKEN = "taken";
    private static final int VALUES_BETWEEN_LOOKS_AT_THE_CLOCK = 256;
    private static final long NANOSECONDS_BETWEEN_TURNS = 50_000_000;

    private final FilesOfAppElsewhere files;
    private final Debugger debugger;
    private final Queue<String> arrived = new ArrayDeque<>();
    private Optional<Interpreter> watched = Optional.empty();
    private Optional<HeldRun> heldRun = Optional.empty();
    private DapSession session;
    private boolean isTaking;
    private int values;
    private long lastTurn = System.nanoTime();

    private PageDebugger(List<String> namesOfFolder) {
        files = new FilesOfAppElsewhere(namesOfFolder, CarriedAppFiles::readText);
        debugger = new Debugger(files, this);
        session = openSession();
    }

    static Optional<PageDebugger> fromArguments(List<String> arguments) {
        return arguments.stream().filter(PageDebugger::isForDebugger).findFirst()
                .map(asked -> new PageDebugger(List.of(asked.substring(DEBUGGED.length()).split("\n"))));
    }

    static boolean isForDebugger(String argument) {
        return argument.startsWith(DEBUGGED);
    }

    Extension breakpointWord() {
        return debugger.breakpointWord();
    }

    void watch(Interpreter interpreter) {
        watched = Optional.of(interpreter);
        debugger.watch(interpreter);
    }

    void tellPrinted(String text) {
        session.tellRunPrinted(text);
    }

    void tellEnded(ScriptOutcome outcome) {
        session.tellRunEnded(outcome);
    }

    void take(String message) {
        arrived.add(message);
        if (!isTaking) {
            isTaking = true;
            new Thread(this::takeEveryMessage).start();
        }
    }

    private void takeEveryMessage() {
        while (!arrived.isEmpty()) {
            if (session.hasLeft()) {
                session = openSession();
            }
            session.take(arrived.remove());
        }
        isTaking = false;
        Optional<HeldRun> waiting = heldRun;
        heldRun = Optional.empty();
        waiting.ifPresent(run -> run.resolve().accept(TAKEN));
    }

    private record HeldRun(JSConsumer<String> resolve) {
    }

    private DapSession openSession() {
        return new DapSession(PageDebugger::postToEditor, debugger, files,
                new AppRunningAlready(() -> watched.ifPresent(Interpreter::close)));
    }

    @Override
    public void awaitNext() {
        new JSPromise<String>((taken, refused) -> heldRun = Optional.of(new HeldRun(taken))).await();
    }

    @Override
    public void takeArrived() {
        values++;
        if (values < VALUES_BETWEEN_LOOKS_AT_THE_CLOCK) {
            return;
        }
        values = 0;
        long now = System.nanoTime();
        if (now - lastTurn > NANOSECONDS_BETWEEN_TURNS) {
            giveBrowserTurn().await();
            lastTurn = System.nanoTime();
        }
    }

    @JSBody(params = "message", script = "self.postMessage({ type: 'to-editor', message: message });")
    private static native void postToEditor(String message);

    @JSBody(script = "return new Promise(function (given) { setTimeout(given, 0); });")
    private static native JSPromise<?> giveBrowserTurn();
}
