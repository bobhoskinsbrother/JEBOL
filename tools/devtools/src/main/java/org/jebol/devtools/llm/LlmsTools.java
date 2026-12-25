package org.jebol.devtools.llm;

import org.jebol.debug.dap.Message;
import org.jebol.devtools.llm.AppInHand.Wait;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

public final class LlmsTools implements AutoCloseable {

    private static final String INSTRUCTIONS = """
            JEBOL runs REBOL 3 scripts and apps. Work on an app like this: run_app starts it, with its debugger on.
            Change its files with your own tools: each save starts the app again at once, for whoever is looking at it
            too. Then call check_app, which answers about the files as they are now: whether they load, what was
            printed, where it stopped and why. When it stops at an error or a breakpoint, look and evaluate work inside
            it, and resume lets it go on. Give until with a text the app prints, to be answered as soon as it does.
            When you are not sure what a word of the language does, ask word, or try it with evaluate.""";
    private static final Pattern ONE_WORD = Pattern.compile("[^\\s\\[\\](){}\"/;%#@:,]+");
    private static final Pattern COLOUR = Pattern.compile("\u001b\\[[0-9;]*m");
    private static final int USUAL_WAIT = 3;
    private static final int USUAL_WAIT_FOR_CODE = 10;
    private static final int NEWEST_CALL = 1;
    private static final String APP = "app";
    private static final String SESSION = "session";

    private final Path here;
    private final List<String> ourselves;
    private final String java;
    private final List<AskedBreakpoint> breakpoints = new ArrayList<>();
    private Optional<AppInHand> app = Optional.empty();
    private Optional<AskingSession> session = Optional.empty();

    public LlmsTools(Path here, String java, List<String> ourselves) {
        this.here = here;
        this.java = java;
        this.ourselves = ourselves;
    }

    public void serve(InputStream arriving, OutputStream leaving, String version) throws IOException {
        Runtime.getRuntime().addShutdownHook(new Thread(this::close));
        new ToolServer(version, INSTRUCTIONS, list()).serve(arriving, leaving);
    }

    private List<Tool> list() {
        Argument until = Argument.text("until", "Answer as soon as the app has printed this").orLeftOut();
        Argument wait = Argument.wholeNumber("wait",
                "The most seconds to wait. An app that stops, ends or waits for its user is answered for at once; one that is "
                        + "busy, after this, or " + USUAL_WAIT + " if left out").orLeftOut();
        Argument waitForCode = Argument.wholeNumber("wait",
                "The most seconds the code may take, " + USUAL_WAIT_FOR_CODE + " if left out").orLeftOut();
        Argument call = Argument.wholeNumber("call", "Which open call, 1 for the newest, which it is if left out")
                .orLeftOut();
        return List.of(
                Tool.named("run_app", "Run the app", """
                        Starts an app with its debugger on, in place of the one that is running, and says what it did. \
                        It starts again by itself each time one of its files is saved.""")
                        .taking(Argument.text("folder", "The app's folder, with app.reb in it. This one if left out")
                                .orLeftOut())
                        .taking(Argument.oneOf("place", "here, on this computer, which it is if left out; page, in a "
                                + "browser, for which the answer has the address to open; android, on an attached phone "
                                + "or an open emulator; or ios, in the open simulator of a Mac",
                                PlaceOfApp.words()).orLeftOut())
                        .taking(Argument.text("device", "Which phone or simulator, as adb or simctl names it, "
                                + "where there is more than one").orLeftOut())
                        .taking(Argument.oneOf("stop_at_errors", "Which errors stop the app where they happen: "
                                + "those nothing catches, which it is if left out, every one, or none",
                                "uncaught", "every", "none").orLeftOut())
                        .taking(until).taking(wait).doing(this::runApp),
                Tool.named("check_app", "See what a change did", """
                        Says how the app is with its files as they are now, never as they were before a save: whether \
                        they load, what was printed since the last answer, and where it stopped or how it ended.""")
                        .taking(until).taking(wait).onlyReading()
                        .doing(given -> requireApp().check(readWait(given))),
                Tool.named("stop_app", "Stop the app", "Ends the app that run_app started.").doing(this::stopApp),
                Tool.named("set_breakpoint", "Set a breakpoint", """
                        Stops the app at a line, or prints a message there and goes on. It is kept when the app starts \
                        again, and can be set before there is an app.""")
                        .taking(Argument.text("file", "The script, from the app's folder"))
                        .taking(Argument.wholeNumber("line", "The line, counted from 1"))
                        .taking(Argument.text("condition", "REBOL code: stop only when it is true").orLeftOut())
                        .taking(Argument.text("message", "Print this and go on, with the value of {code} in it")
                                .orLeftOut())
                        .doing(this::setBreakpoint),
                Tool.named("clear_breakpoints", "Clear breakpoints", "Takes away one, those of a file, or all.")
                        .taking(Argument.text("file", "The script. All of them if left out").orLeftOut())
                        .taking(Argument.wholeNumber("line", "The line. All the file's if left out").orLeftOut())
                        .doing(this::clearBreakpoints),
                Tool.named("resume", "Let the app go on", """
                        Lets a stopped app go on, or over, into or out of a call, and says where it stopped next. \
                        pause stops one that is going on.""")
                        .taking(Argument.oneOf("how", "on until something stops it, over the call on this line, "
                                + "into it, out of the open call, or pause", "on", "over", "into", "out", "pause"))
                        .taking(until).taking(wait)
                        .doing(given -> requireApp().resume(given.text("how").orElseThrow(), readWait(given))),
                Tool.named("look", "Look round a stopped app", """
                        The lines round where the app is stopped, its open calls, and the words of one of them with \
                        their values; or, with value, what is inside one value.""")
                        .taking(call)
                        .taking(Argument.text("value", "A word, a path or code whose value to look inside").orLeftOut())
                        .onlyReading()
                        .doing(given -> requireApp().look(readCall(given), given.text("value"))),
                Tool.named("evaluate", "Run REBOL code", """
                        Runs code and gives its value, what it printed, or its error. In the app where it is stopped, if \
                        it is; otherwise in a session of its own, which keeps the words it defines.""")
                        .taking(Argument.text("code", "The REBOL code"))
                        .taking(call)
                        .taking(Argument.oneOf("in", "app, to run it in the app that is going on, which is held for as "
                                + "long as it takes, or session, to use the session while the app is stopped",
                                APP, SESSION).orLeftOut())
                        .taking(waitForCode).doing(this::evaluate),
                Tool.named("word", "Describe a word", """
                        What a word of the language is: its kind, the values and refinements it takes, and its help.""")
                        .taking(Argument.text("name", "The word, such as append")).onlyReading()
                        .doing(this::describeWord));
    }

    private static Wait readWait(Message given) {
        return new Wait(given.text("until"), Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT)));
    }

    private static int readCall(Message given) {
        return given.number("call").orElse(NEWEST_CALL);
    }

    private synchronized AppInHand requireApp() {
        return app.orElseThrow(() -> new ToolFailed("no app is running: run_app starts one"));
    }

    private String runApp(Message given) {
        Path folder = here.resolve(given.text("folder").orElse("")).normalize();
        if (!Files.isRegularFile(folder.resolve("app.reb"))) {
            throw new ToolFailed("there is no app.reb in " + folder + ", so it is not an app's folder");
        }
        AppInHand begun;
        List<AskedBreakpoint> asked;
        synchronized (this) {
            closeApp();
            List<String> command = new ArrayList<>(ourselves);
            command.addAll(List.of("run", "--debug-port", "0"));
            PlaceOfApp place = PlaceOfApp.named(given.text("place"));
            command.addAll(place.chooseWith(given.text("device")));
            command.add(folder.toString());
            begun = new AppInHand(command, folder, place);
            app = Optional.of(begun);
            asked = List.copyOf(breakpoints);
        }
        return begun.begin(asked, given.text("stop_at_errors").orElse(""), readWait(given));
    }

    private synchronized String stopApp(Message given) {
        requireApp();
        closeApp();
        return "The app is stopped.";
    }

    private void closeApp() {
        app.ifPresent(AppInHand::close);
        app = Optional.empty();
    }

    private Path findFile(String named) {
        return app.map(AppInHand::folder).orElse(here).resolve(named).normalize();
    }

    private synchronized String setBreakpoint(Message given) {
        Path file = findFile(given.text("file").orElseThrow());
        int line = given.number("line").orElseThrow();
        if (!Files.isRegularFile(file)) {
            throw new ToolFailed("there is no " + file);
        }
        breakpoints.removeIf(each -> each.file().equals(file) && each.line() == line);
        breakpoints.add(new AskedBreakpoint(file, line, given.text("condition"), given.text("message")));
        String place = given.text("file").orElseThrow() + " line ";
        if (app.isEmpty()) {
            return "It is kept, and the app will have it at " + place + line + " when it runs.";
        }
        Message standing = app.get().setBreakpoints(file, breakpoints).getLast();
        return standing.isSet("verified")
                ? "It stands at " + place + standing.number("line").orElse(line) + "."
                : "It does not stand: " + standing.text("message").orElse("");
    }

    private synchronized String clearBreakpoints(Message given) {
        Optional<Path> file = given.text("file").map(this::findFile);
        List<AskedBreakpoint> cleared = breakpoints.stream()
                .filter(each -> file.isEmpty() || each.file().equals(file.get()))
                .filter(each -> given.number("line").orElse(each.line()) == each.line()).toList();
        breakpoints.removeAll(cleared);
        app.ifPresent(running -> cleared.stream().map(AskedBreakpoint::file).distinct()
                .forEach(each -> running.setBreakpoints(each, breakpoints)));
        return breakpoints.isEmpty() ? "There are no breakpoints now." : "Left: " + String.join(", ",
                breakpoints.stream().map(each -> each.file().getFileName() + " line " + each.line()).toList());
    }

    private String evaluate(Message given) {
        String code = given.text("code").orElseThrow();
        Duration longest = Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT_FOR_CODE));
        String where = given.text("in").orElseGet(() -> isAppStopped() ? APP : SESSION);
        if (where.equals(SESSION)) {
            return openSession().evaluate(code, longest);
        }
        AppInHand running = requireApp();
        return running.isStopped()
                ? running.evaluate(code, readCall(given), longest)
                : running.evaluateAsItRuns(code, longest);
    }

    private synchronized boolean isAppStopped() {
        return app.filter(AppInHand::isStopped).isPresent();
    }

    private synchronized AskingSession openSession() {
        if (session.filter(AskingSession::isAlive).isEmpty()) {
            session.ifPresent(AskingSession::close);
            session = Optional.of(new AskingSession(java, app.map(AppInHand::folder).orElse(here)));
        }
        return session.get();
    }

    private String describeWord(Message given) {
        String name = given.text("name").orElseThrow().strip();
        if (!ONE_WORD.matcher(name).matches()) {
            throw new ToolFailed("name is one word, such as append");
        }
        String help = evaluate(Message.empty().with("code", "help " + name));
        return COLOUR.matcher(help).replaceAll("").replace("It gives no value.", "").strip();
    }

    @Override
    public synchronized void close() {
        closeApp();
        session.ifPresent(AskingSession::close);
        session = Optional.empty();
    }
}
