package org.jebol.debug.dap;

import org.jebol.debug.Debugger;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class RunElsewhere {

    private static final Set<String> ASKED_OF_RUN = Set.of("stackTrace", "scopes", "variables", "setVariable",
            "evaluate", DapSession.AWAIT_VALUE, "continue", "next", "stepIn", "stepOut", "pause");
    private static final Set<String> GOES_ON = Set.of("continue", "next", "stepIn", "stepOut");
    private static final Set<String> SETS_UP = Set.of("initialize", "attach", "setBreakpoints",
            "setExceptionBreakpoints", "configurationDone");
    private static final Set<String> TOLD_OF_RUN = Set.of("stopped", "continued", "output", "runWaits");
    private static final String LAST_OF_SETTING_UP = "configurationDone";
    private static final String CHECK_FILES = "checkFiles";
    private static final String NOT_OPEN = "the app is not open";
    private static final String WAS_CLOSED = "The app was closed.";

    private final Debugger breakpointsHere;
    private final EditorsNames names;
    private final Map<List<String>, Message> setUp = new LinkedHashMap<>();
    private final Map<Integer, Message> unanswered = new HashMap<>();
    private final FollowedRuns runs = new FollowedRuns();
    private Optional<EditorsLine> app = Optional.empty();
    private Optional<DapSession> editor = Optional.empty();
    private boolean isHeld;
    private int asked;

    public RunElsewhere(Debugger breakpointsHere) {
        this(breakpointsHere, EditorsNames.unchanged());
    }

    public RunElsewhere(Debugger breakpointsHere, EditorsNames names) {
        this.breakpointsHere = breakpointsHere;
        this.names = names;
    }

    public void opened(EditorsLine line, int start) {
        connected(line);
        runBegan(start);
    }

    private void runBegan(int start) {
        breakpointsHere.placeBreakpointsAgain();
        runs.began(start);
    }

    synchronized void connected(EditorsLine line) {
        letAppGo(false);
        loseApp();
        app = Optional.of(line);
        if (editor.isPresent()) {
            setUp.values().forEach(this::sendToApp);
        }
    }

    public synchronized void closed(EditorsLine line) {
        if (isApp(line)) {
            loseApp();
            runs.ended(WAS_CLOSED);
        }
    }

    private synchronized boolean isApp(EditorsLine line) {
        return app.equals(Optional.of(line));
    }

    public void willStartAgain() {
        runs.willStartAgain();
    }

    public int newestStart() {
        return runs.newestStart();
    }

    public synchronized RunningCopy describeRun(RunFollower follower, List<String> problems) {
        return runs.describe(follower, problems, app.isPresent());
    }

    private void loseApp() {
        app = Optional.empty();
        editor.ifPresent(told -> {
            unanswered.values().forEach(request -> told.refuse(request, NOT_OPEN));
            if (isHeld) {
                told.wentOn();
            }
        });
        unanswered.clear();
        isHeld = false;
    }

    public void hear(EditorsLine line, String said) {
        hear(line, Message.read(said));
    }

    void hear(EditorsLine line, Message message) {
        if (!isApp(line)) {
            return;
        }
        if (message.text("type").equals(Optional.of("response"))) {
            passOnAnswer(message);
            return;
        }
        String event = message.text("event").orElse("");
        switch (event) {
            case DapSession.RUN_BEGAN -> runBegan(message.part("body").number(DapSession.START).orElse(0));
            case DapSession.RUN_ENDED -> runs.ended(message.part("body").text("ending").orElse(""));
            default -> passOnEvent(event, message);
        }
    }

    private synchronized void passOnEvent(String event, Message message) {
        if (editor.isPresent() && TOLD_OF_RUN.contains(event)) {
            isHeld = event.equals("stopped") || (isHeld && !event.equals("continued"));
            editor.get().send(message);
        }
    }

    private synchronized void passOnAnswer(Message answer) {
        Message request = unanswered.remove(answer.number("request_seq").orElse(0));
        if (request == null || editor.isEmpty()) {
            return;
        }
        if (answer.isSet("success") && GOES_ON.contains(request.text("command").orElse(""))) {
            isHeld = false;
        }
        editor.get().send(names.useEditorNames(answer).with("request_seq", request.number("seq").orElse(0)));
    }

    static boolean isAskedOfRun(String command) {
        return ASKED_OF_RUN.contains(command);
    }

    synchronized void ask(Message request) {
        if (editor.isEmpty() || app.isEmpty()) {
            throw new IllegalArgumentException(NOT_OPEN);
        }
        unanswered.put(sendToApp(request), request);
    }

    synchronized void wasAnsweredHere(DapSession session, Message answered) {
        Message request = names.useAppNames(answered);
        String command = request.text("command").orElse("");
        if (command.equals(CHECK_FILES)) {
            haveAppTellOfItsRun();
        }
        if (!SETS_UP.contains(command)) {
            return;
        }
        setUp.put(List.of(command, request.part("arguments").part("source").text("path").orElse("")), request);
        if (command.equals(LAST_OF_SETTING_UP)) {
            editor = Optional.of(session);
            setUp.values().forEach(this::sendToApp);
        } else if (editor.isPresent()) {
            sendToApp(request);
        }
    }

    private void haveAppTellOfItsRun() {
        Message request = Message.empty().with("type", "request").with("command", DapSession.FOLLOW_RUN);
        if (setUp.put(List.of(DapSession.FOLLOW_RUN), request) == null && editor.isPresent()) {
            sendToApp(request);
        }
    }

    synchronized void leave(boolean asksToEnd) {
        letAppGo(asksToEnd);
        runs.forgetFollower();
        editor = Optional.empty();
        setUp.clear();
        unanswered.clear();
        isHeld = false;
    }

    private void letAppGo(boolean asksToEnd) {
        if (editor.isPresent()) {
            sendToApp(Message.empty().with("type", "request").with("command", "disconnect")
                    .with("arguments", Message.empty().with("terminateDebuggee", asksToEnd)));
        }
    }

    private int sendToApp(Message request) {
        asked++;
        app.ifPresent(line -> line.send(request.with("seq", asked).write()));
        return asked;
    }
}
