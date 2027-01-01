package dev.jebol.debug.dap;

import dev.jebol.debug.Debugger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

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
    private static final String WENT_AWAY =
            "The app's page went away without being closed. Its tab or its browser may have crashed.";

    private static final class Editor {

        private final DapSession session;
        private final int number;
        private final Map<List<String>, Message> setUp = new LinkedHashMap<>();
        private boolean isSetUp;
        private boolean isHeld;

        private Editor(DapSession session, int number) {
            this.session = session;
            this.number = number;
        }
    }

    private record Unanswered(Editor asking, Message request) {
    }

    private static final class OpenApp {

        private final EditorsLine line;
        private Optional<Integer> start = Optional.empty();
        private Optional<String> ending = Optional.empty();

        private OpenApp(EditorsLine line) {
            this.line = line;
        }

        private void began(int given) {
            start = Optional.of(given);
            ending = Optional.empty();
        }

        private boolean hasFilesOf(int newestStart) {
            return start.filter(given -> given >= newestStart).isPresent();
        }
    }

    private final Debugger breakpointsHere;
    private final EditorsNames names;
    private final Map<Integer, Editor> editors = new LinkedHashMap<>();
    private final Map<Integer, Unanswered> unanswered = new HashMap<>();
    private final FollowedRuns runs = new FollowedRuns();
    private final List<OpenApp> openNewestFirst = new ArrayList<>();
    private Optional<OpenApp> app = Optional.empty();
    private int asked;
    private int joined;

    public RunElsewhere(Debugger breakpointsHere) {
        this(breakpointsHere, EditorsNames.unchanged());
    }

    public RunElsewhere(Debugger breakpointsHere, EditorsNames names) {
        this.breakpointsHere = breakpointsHere;
        this.names = names;
    }

    public void opened(EditorsLine line, int start) {
        connected(line);
        noteBegan(line, start);
        runBegan(start);
    }

    private synchronized void noteBegan(EditorsLine line, int start) {
        find(line).ifPresent(opened -> opened.began(start));
    }

    private void runBegan(int start) {
        breakpointsHere.placeBreakpointsAgain();
        runs.began(start);
    }

    synchronized void connected(EditorsLine line) {
        listSetUp().forEach(editor -> letAppGo(editor, false));
        loseApp();
        OpenApp opened = new OpenApp(line);
        openNewestFirst.add(0, opened);
        app = Optional.of(opened);
        listSetUp().forEach(this::setUpInApp);
    }

    private synchronized Optional<OpenApp> find(EditorsLine line) {
        return openNewestFirst.stream().filter(each -> each.line == line).findFirst();
    }

    private Stream<Editor> listSetUp() {
        return editors.values().stream().filter(editor -> editor.isSetUp);
    }

    private void setUpInApp(Editor editor) {
        editor.setUp.values().forEach(request -> sendToApp(editor, request));
    }

    public void closed(EditorsLine line) {
        remove(line, WAS_CLOSED);
    }

    public void lost(EditorsLine line) {
        remove(line, WENT_AWAY);
    }

    private synchronized void remove(EditorsLine line, String ending) {
        boolean wasDebugged = isApp(line);
        openNewestFirst.removeIf(each -> each.line == line);
        if (wasDebugged) {
            loseApp();
            runs.ended(ending);
            findLastWithNewestFiles().ifPresent(this::debugAgain);
        }
    }

    private Optional<OpenApp> findLastWithNewestFiles() {
        int newestStart = runs.newestStart();
        return openNewestFirst.stream().filter(each -> each.hasFilesOf(newestStart)).findFirst();
    }

    private void debugAgain(OpenApp earlier) {
        app = Optional.of(earlier);
        earlier.start.ifPresent(runs::began);
        listSetUp().forEach(this::setUpInApp);
        earlier.ending.ifPresent(runs::ended);
    }

    private synchronized boolean isApp(EditorsLine line) {
        return app.filter(debugged -> debugged.line == line).isPresent();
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
        unanswered.values().forEach(each -> each.asking().session.refuse(each.request(), NOT_OPEN));
        unanswered.clear();
        for (Editor editor : editors.values()) {
            if (editor.isHeld) {
                editor.isHeld = false;
                editor.session.wentOn();
            }
        }
    }

    public void hear(EditorsLine line, String said) {
        hear(line, Message.read(said));
    }

    void hear(EditorsLine line, Message message) {
        noteRun(line, message);
        if (!isApp(line)) {
            return;
        }
        if (message.text("type").equals(Optional.of("response"))) {
            passOnAnswer(message);
            return;
        }
        String event = message.text("event").orElse("");
        switch (event) {
            case DapSession.RUN_BEGAN -> runBegan(readStart(message));
            case DapSession.RUN_ENDED -> runs.ended(readEnding(message));
            default -> passOnEvent(event, message);
        }
    }

    private synchronized void noteRun(EditorsLine line, Message message) {
        switch (message.text("event").orElse("")) {
            case DapSession.RUN_BEGAN -> noteBegan(line, readStart(message));
            case DapSession.RUN_ENDED ->
                    find(line).ifPresent(speaking -> speaking.ending = Optional.of(readEnding(message)));
            default -> { }
        }
    }

    private static int readStart(Message message) {
        return message.part("body").number(DapSession.START).orElse(0);
    }

    private static String readEnding(Message message) {
        return message.part("body").text("ending").orElse("");
    }

    private synchronized void passOnEvent(String event, Message message) {
        Editor told = editors.get(message.number(SessionsInApp.EDITOR).orElse(0));
        if (told != null && TOLD_OF_RUN.contains(event)) {
            told.isHeld = event.equals("stopped") || (told.isHeld && !event.equals("continued"));
            told.session.send(message.without(SessionsInApp.EDITOR));
        }
    }

    private synchronized void passOnAnswer(Message answer) {
        Unanswered answered = unanswered.remove(answer.number("request_seq").orElse(0));
        if (answered == null) {
            return;
        }
        Message request = answered.request();
        if (answer.isSet("success") && GOES_ON.contains(request.text("command").orElse(""))) {
            answered.asking().isHeld = false;
        }
        answered.asking().session.send(names.useEditorNames(answer).without(SessionsInApp.EDITOR)
                .with("request_seq", request.number("seq").orElse(0)));
    }

    static boolean isAskedOfRun(String command) {
        return ASKED_OF_RUN.contains(command);
    }

    synchronized void ask(DapSession asking, Message request) {
        Optional<Editor> editor = find(asking).filter(known -> known.isSetUp);
        if (editor.isEmpty() || app.isEmpty()) {
            throw new IllegalArgumentException(NOT_OPEN);
        }
        unanswered.put(sendToApp(editor.get(), request), new Unanswered(editor.get(), request));
    }

    private Optional<Editor> find(DapSession session) {
        return editors.values().stream().filter(editor -> editor.session == session).findFirst();
    }

    private Editor findOrJoin(DapSession session) {
        return find(session).orElseGet(() -> {
            joined++;
            Editor joining = new Editor(session, joined);
            editors.put(joining.number, joining);
            return joining;
        });
    }

    synchronized void wasAnsweredHere(DapSession session, Message answered) {
        Message request = names.useAppNames(answered);
        String command = request.text("command").orElse("");
        Editor editor = findOrJoin(session);
        if (command.equals(CHECK_FILES)) {
            haveAppTellOfItsRun(editor);
        }
        if (!SETS_UP.contains(command)) {
            return;
        }
        editor.setUp.put(List.of(command, request.part("arguments").part("source").text("path").orElse("")), request);
        if (command.equals(LAST_OF_SETTING_UP)) {
            editor.isSetUp = true;
            setUpInApp(editor);
        } else if (editor.isSetUp) {
            sendToApp(editor, request);
        }
    }

    private void haveAppTellOfItsRun(Editor editor) {
        Message request = Message.empty().with("type", "request").with("command", DapSession.FOLLOW_RUN);
        if (editor.setUp.put(List.of(DapSession.FOLLOW_RUN), request) == null && editor.isSetUp) {
            sendToApp(editor, request);
        }
    }

    synchronized void leave(DapSession leaving, boolean asksToEnd) {
        runs.forgetFollower(leaving);
        find(leaving).ifPresent(editor -> {
            if (editor.isSetUp) {
                letAppGo(editor, asksToEnd);
            }
            editors.remove(editor.number);
            unanswered.values().removeIf(each -> each.asking() == editor);
        });
    }

    private void letAppGo(Editor editor, boolean asksToEnd) {
        sendToApp(editor, Message.empty().with("type", "request").with("command", DapSession.DISCONNECT)
                .with("arguments", Message.empty().with("terminateDebuggee", asksToEnd)));
    }

    private int sendToApp(Editor from, Message request) {
        asked++;
        app.ifPresent(debugged -> debugged.line.send(
                request.with("seq", asked).with(SessionsInApp.EDITOR, from.number).write()));
        return asked;
    }
}
