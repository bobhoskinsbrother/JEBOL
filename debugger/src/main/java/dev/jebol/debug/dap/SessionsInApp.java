package dev.jebol.debug.dap;

import dev.jebol.application.ScriptOutcome;
import dev.jebol.debug.Debugger;
import dev.jebol.debug.SourceFiles;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class SessionsInApp {

    static final String EDITOR = "editor";

    private final EditorsLine line;
    private final Debugger debugger;
    private final SourceFiles files;
    private final DebuggedApp app;
    private final Map<Integer, DapSession> sessions = new LinkedHashMap<>();

    public SessionsInApp(EditorsLine line, Debugger debugger, SourceFiles files, Runnable endApp) {
        this.line = line;
        this.debugger = debugger;
        this.files = files;
        this.app = new AppRunningAlready(endApp);
    }

    public void take(String message) {
        take(Message.read(message));
    }

    void take(Message message) {
        if (saysThatLineIsLost(message)) {
            listEditors().forEach(editor -> take(editor, message));
        } else {
            take(message.number(EDITOR).orElse(0), message);
        }
    }

    private static boolean saysThatLineIsLost(Message message) {
        return message.number(EDITOR).isEmpty()
                && message.text("command").equals(Optional.of(DapSession.DISCONNECT));
    }

    private synchronized List<Integer> listEditors() {
        return new ArrayList<>(sessions.keySet());
    }

    private void take(int editor, Message message) {
        DapSession session = findOrOpen(editor);
        session.take(message);
        if (session.hasLeft()) {
            forget(editor);
        }
    }

    private synchronized DapSession findOrOpen(int editor) {
        return sessions.computeIfAbsent(editor,
                joining -> new DapSession(line, debugger, files, app, Optional.empty(), Optional.of(joining)));
    }

    private synchronized void forget(int editor) {
        sessions.remove(editor);
    }

    private synchronized List<DapSession> list() {
        return new ArrayList<>(sessions.values());
    }

    public void tellRunBegan(int start) {
        tell(DapSession.RUN_BEGAN, Message.empty().with(DapSession.START, start));
    }

    public void tellRunPrinted(String text) {
        list().forEach(session -> session.tellRunPrinted(text));
    }

    public void tellRunEnded(ScriptOutcome outcome) {
        if (outcome.errorId().isPresent()) {
            tellRunPrinted(outcome.display() + "\n");
        }
        tell(DapSession.RUN_ENDED, Message.empty().with("ending", describeEnding(outcome)));
    }

    private static String describeEnding(ScriptOutcome outcome) {
        return switch (outcome.conclusion()) {
            case PRODUCED_VALUE -> "The app has ended.";
            case QUIT_EARLY -> "The app quit.";
            case CANCELLED -> "The app was stopped.";
            case RAISED, TIMED_OUT, HALTED -> "The app stopped at an error.";
        };
    }

    private void tell(String event, Message body) {
        synchronized (line) {
            line.send(DapSession.describeEvent(event, body).write());
        }
    }

    public void end() {
        list().forEach(DapSession::end);
    }
}
