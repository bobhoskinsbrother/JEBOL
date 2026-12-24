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
            "evaluate", "continue", "next", "stepIn", "stepOut", "pause");
    private static final Set<String> GOES_ON = Set.of("continue", "next", "stepIn", "stepOut");
    private static final Set<String> SETS_UP = Set.of("initialize", "attach", "setBreakpoints",
            "setExceptionBreakpoints", "configurationDone");
    private static final Set<String> TOLD_OF_RUN = Set.of("stopped", "continued", "output");
    private static final String LAST_OF_SETTING_UP = "configurationDone";
    private static final String NOT_OPEN = "the app is not open";

    private final Debugger breakpointsHere;
    private final EditorsNames names;
    private final Map<List<String>, Message> setUp = new LinkedHashMap<>();
    private final Map<Integer, Message> unanswered = new HashMap<>();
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

    public void opened(EditorsLine line) {
        breakpointsHere.placeBreakpointsAgain();
        replaceApp(line);
    }

    private synchronized void replaceApp(EditorsLine line) {
        letAppGo(false);
        loseApp();
        app = Optional.of(line);
        if (editor.isPresent()) {
            setUp.values().forEach(this::sendToApp);
        }
    }

    public synchronized void closed(EditorsLine line) {
        if (app.equals(Optional.of(line))) {
            loseApp();
        }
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

    public synchronized void hear(EditorsLine line, String said) {
        if (editor.isEmpty() || !app.equals(Optional.of(line))) {
            return;
        }
        Message message = Message.read(said);
        if (message.text("type").equals(Optional.of("response"))) {
            Optional.ofNullable(unanswered.remove(message.number("request_seq").orElse(0)))
                    .ifPresent(request -> passOnAnswer(message, request));
        } else {
            message.text("event").filter(TOLD_OF_RUN::contains).ifPresent(event -> {
                isHeld = event.equals("stopped") || (isHeld && !event.equals("continued"));
                editor.get().send(message);
            });
        }
    }

    private void passOnAnswer(Message answer, Message request) {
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

    synchronized void leave(boolean asksToEnd) {
        letAppGo(asksToEnd);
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
