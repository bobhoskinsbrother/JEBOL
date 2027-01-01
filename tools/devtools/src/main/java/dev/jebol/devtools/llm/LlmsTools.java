package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import dev.jebol.devtools.KnownExtensions;
import dev.jebol.devtools.Manual;
import dev.jebol.devtools.llm.AppInHand.Wait;
import dev.jebol.devtools.llm.AppTester.Asked;
import dev.jebol.devtools.llm.AppTester.WhenAppStops;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class LlmsTools implements AutoCloseable {

    private static final String INSTRUCTIONS = """
            JEBOL runs REBOL 3 scripts and apps. Work on an app like this: run_app starts it, with its debugger on.
            Change its files with your own tools: each save starts the app again at once, for whoever is looking at it
            too. Then call check_app, which answers about the files as they are now: whether they load, what was
            printed, where it stopped and why. When it stops at an error or a breakpoint, look and evaluate work inside
            it, and resume lets it go on. Give until with a text the app prints, to be answered as soon as it does.
            For an app with windows, see_app shows them, use_app clicks and types in them, and test_app runs the tests
            in its folder tests. Write one for what you change, in the same steps as use_app takes.
            When you are not sure what a word of the language does, ask word, or try it with evaluate. Ask dialect
            before you write a layout for VIEW or a block for DRAW, and match when one does not show what you wrote.
            The manual's pages are this server's resources: jebol://manual/language/index is the language.
            An app can use these extensions, by name, as in import 'sqlite: %s. None shows in system/schemes before it is
            imported, so ask word about one: it says where it is available, and jebol://manual/extensions/index has each.""";
    private static final String NEW_APP = "new_app";
    private static final Map<String, Ability> NEEDED = Map.ofEntries(
            Map.entry("run_app", Ability.RUN), Map.entry("check_app", Ability.RUN), Map.entry("stop_app", Ability.RUN),
            Map.entry("see_app", Ability.USE), Map.entry("use_app", Ability.USE), Map.entry("test_app", Ability.TEST),
            Map.entry("set_breakpoint", Ability.DEBUG), Map.entry("clear_breakpoints", Ability.DEBUG),
            Map.entry("resume", Ability.DEBUG), Map.entry("look", Ability.DEBUG),
            Map.entry("evaluate", Ability.CODE), Map.entry("run_script", Ability.CODE),
            Map.entry("word", Ability.CODE), Map.entry("dialect", Ability.CODE),
            Map.entry("match", Ability.CODE),
            Map.entry(NEW_APP, Ability.PACKAGE), Map.entry("package_app", Ability.PACKAGE));
    private static final String PLATFORMS_TO_NAME = "Which of linux, mac, windows, web, android and ios, as in "
            + "linux, web. ";
    private static final int USUAL_WAIT_FOR_PACKAGES = 600;
    private static final Pattern COMMAS = Pattern.compile(",");
    private static final Pattern ONE_WORD = Pattern.compile("(?!'|[+\\-.]?\\d)[^\\s\\[\\](){}\"/;%#@:,]+");
    private static final String HELP_AND_ORIGIN = """
            help %1$s
            either all [value? '%1$s any-function? get '%1$s same? get '%1$s select lib '%1$s] ['language] ['elsewhere]
            """;
    private static final String TYPES_OF_DIALECT = """
            foreach word words-of system/dialects/%1$s [
                print [word mold/flat select system/dialects/%1$s word]
            ]
            """;
    private static final String OF_THE_LANGUAGE = "== language\nword!";
    private static final Pattern COLOUR = Pattern.compile("\u001b\\[[0-9;]*m");
    private static final int USUAL_WAIT = 3;
    private static final int USUAL_WAIT_FOR_CODE = 10;
    private static final int USUAL_WAIT_FOR_STEPS = 30;
    private static final int USUAL_WAIT_FOR_TESTS = 120;
    private static final int NEWEST_CALL = 1;
    private static final String YES = "yes";
    private static final String NO = "no";
    private static final String APP = "app";
    private static final String SESSION = "session";
    private static final String LAYOUT = "layout";

    private final Path here;
    private final List<String> ourselves;
    private final String java;
    private final AgainstRebol againstRebol = new AgainstRebol();
    private final List<AskedBreakpoint> breakpoints = new ArrayList<>();
    private Optional<AppInUse> inUse = Optional.empty();
    private Optional<LocalService> service = Optional.empty();
    private Optional<AskingSession> session = Optional.empty();
    private Optional<AskingSession> layoutSession = Optional.empty();
    private volatile Path newestFolder;

    public LlmsTools(Path here, String java, List<String> ourselves) {
        this.here = here;
        this.newestFolder = here;
        this.java = java;
        this.ourselves = ourselves;
    }

    public void serve(InputStream arriving, OutputStream leaving, String version) throws IOException {
        Runtime.getRuntime().addShutdownHook(new Thread(this::close));
        new ToolServer(version, writeInstructions(), listAsAllowed(), Manual.carried()).serve(arriving, leaving);
    }

    private static String writeInstructions() {
        return INSTRUCTIONS.formatted(String.join(", ", new TreeSet<>(KnownExtensions.names())));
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
                        Starts an app with its debugger on, and says what it did. If a person has the app open with \
                        its debugger on, it is that one you work on, and they see what you do. An app starts again by \
                        itself each time one of its files is saved. You work on one app at a time: a second copy \
                        started from a terminal is not seen by these tools. A program the app starts with call is \
                        ended when the app starts again or stops.""")
                        .taking(Argument.text("folder", "The app's folder, with app.reb in it. This one if left out")
                                .orLeftOut())
                        .taking(Argument.oneOf("place", "where it is open, or here, if left out; here, on this computer; page, in a "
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
                        .doing(this::checkApp),
                Tool.named("see_app", "See the app's windows", """
                        Lists what is in the app's windows, each with its style, name, words, value, place and size, \
                        and shows a picture of the front one, painted by the app itself. The app is the one with its \
                        files as they are now.""")
                        .taking(Argument.wholeNumber("window", "Which window to paint, 1 for the first opened. "
                                + "The front one if left out").orLeftOut())
                        .taking(Argument.oneOf("picture", "no, to be told only the list", YES, NO).orLeftOut())
                        .onlyReading()
                        .showing(this::seeApp),
                Tool.named("use_app", "Use the app as a person does", """
                        Clicks, types and looks in the app's windows, as REBOL steps: \
                        click "Add"  fill entry "Ada"  type "text"  press 'enter  drag 'volume 200x40  \
                        expect [sees "Hello, Ada"]. A face is named by its word, its words, the row of a list, or \
                        a place such as 40x20. expect runs its code again and again until it is true, for 3 seconds or \
                        expect/within [..] 10, so in it only look: code that changes or sends something would do so \
                        each time, and goes in a step of its own before the expect. In it, sees, value-of and face \
                        look at the windows, and the app's own words are there. The app goes on from how it is: what \
                        earlier steps, tests and evaluate changed in it stays changed. The answer has the windows \
                        after the last step, or what went wrong at which line. After a save, leave steps out to do \
                        those of the run before again.""")
                        .taking(Argument.text("steps", "The steps. Those done in the run before if left out").orLeftOut())
                        .taking(Argument.wholeNumber("wait", "The most seconds the steps may take, "
                                + USUAL_WAIT_FOR_STEPS + " if left out").orLeftOut())
                        .doing(this::useApp),
                Tool.named("test_app", "Test the app", """
                        Runs the app's tests in the app that is open: scripts in its folder tests, with a \
                        test "a note is added" [steps] for each, the steps being those of use_app. The app starts \
                        afresh for each file, so nothing that evaluate, use_app or another file set in it is left. The \
                        tests of one file go on in the same app, each from where the one before it ended. Files the \
                        app wrote, and programs it did not start itself, such as a server, stay as they were. \
                        Afterwards the app is as the last test left it. The files that failed the last time come \
                        first. An app that stops at an error or a breakpoint is left there to look into.""")
                        .taking(Argument.text("file", "Only the tests of this file").orLeftOut())
                        .taking(Argument.text("name", "Only the test of this name").orLeftOut())
                        .taking(Argument.wholeNumber("wait", "The most seconds for them all, "
                                + USUAL_WAIT_FOR_TESTS + " if left out").orLeftOut())
                        .doing(this::test),
                Tool.named("stop_app", "Stop the app",
                        "Ends the app if run_app started it, and lets go of one a person has open, which goes on.")
                        .doing(this::stopApp),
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
                        .doing(this::resumeApp),
                Tool.named("look", "Look round a stopped app", """
                        The lines round where the app is stopped, its open calls, and the words of one of them with \
                        their values; or, with value, what is inside one value. Give an object as value to see every \
                        word it has: a path to a word it does not have is an error, not none.""")
                        .taking(call)
                        .taking(Argument.text("value", "A word, a path or code whose value to look inside").orLeftOut())
                        .onlyReading()
                        .doing(this::look),
                Tool.named("evaluate", "Run REBOL code", """
                        Runs code and gives its value, what it printed, or its error. In the app where it is stopped, if \
                        it is; otherwise in a session of its own, which keeps the words it defines and has none of the \
                        app's. What it changes in the app stays changed until the app starts again, which it does at a \
                        save and for each file of test_app.""")
                        .taking(Argument.text("code", "The REBOL code"))
                        .taking(call)
                        .taking(Argument.oneOf("in", "app, to run it in the app that is going on, which is held for as "
                                + "long as it takes, or session, to use the session while the app is stopped",
                                APP, SESSION).orLeftOut())
                        .taking(waitForCode).doing(this::evaluate),
                Tool.named("run_script", "Run a script you do not trust", """
                        Runs a script, or code, in a process of its own that has only what give names, and says how it \
                        ended, what it printed, and every service it asked for. Try one with nothing given first: what \
                        it was refused is what it wants. For code of your own, evaluate.""")
                        .taking(Argument.text("script", "The script's file. Or give code").orLeftOut())
                        .taking(Argument.text("code", "The REBOL code, in place of script").orLeftOut())
                        .taking(Argument.text("give", "What it may use, as in read, clock: read, to read the files in "
                                + "folder; write, to change them too; clock; network, which gets to this computer and "
                                + "its neighbours as well as the internet. Nothing if left out").orLeftOut())
                        .taking(Argument.text("folder", "The only folder whose files it is given. "
                                + "The script's own if left out").orLeftOut())
                        .taking(waitForCode).doing(this::runScript),
                Tool.named(NEW_APP, "Make an app", """
                        Writes a new app in a folder that is not there yet: app.reb, a first script with a window, a \
                        first test, an icon and a project for each platform. Then run_app opens it.""")
                        .taking(Argument.text("folder", "The folder to make, such as my-app"))
                        .taking(Argument.text("title", "The name people see. From the folder's if left out").orLeftOut())
                        .taking(Argument.text("id", "Its id, such as org.ada.notes, which a published app cannot change")
                                .orLeftOut())
                        .taking(Argument.text("platforms", PLATFORMS_TO_NAME + "Every one if left out").orLeftOut())
                        .doing(this::makeApp),
                Tool.named("package_app", "Package the app", """
                        Makes the app's packages, for people to install, and says where each one is. They are signed \
                        for trying out: a person makes the ones to publish. This can take minutes.""")
                        .taking(Argument.text("folder", "The app's folder. The one worked on if left out").orLeftOut())
                        .taking(Argument.text("platforms", PLATFORMS_TO_NAME + "What this computer can make if left out")
                                .orLeftOut())
                        .taking(Argument.wholeNumber("wait", "The most seconds it may take, "
                                + USUAL_WAIT_FOR_PACKAGES + " if left out").orLeftOut())
                        .doing(this::packageApp),
                Tool.named("word", "Describe a word", """
                        What a word of the language is: its kind, the values and refinements it takes, its help, and \
                        for a function of the language whether Rebol 3 has it and how it differs there. Of an \
                        extension, such as sqlite, how an app uses it and where it is available.""")
                        .taking(Argument.text("name", "The word, such as append")).onlyReading()
                        .doing(this::describeWord),
                Tool.named("dialect", "Describe a dialect", """
                        The commands of a dialect: the types of value each takes, what it does, and an example. \
                        layout is what VIEW shows in a window, draw what a gob or the style drawing draws, shape a \
                        path in it, text a block of text in more than one style, and effect what no Rebol 3 paints.""")
                        .taking(Argument.oneOf("name", "Which dialect", DialectNotes.NAMES.toArray(String[]::new)))
                        .taking(Argument.text("command", "Only this command, such as box, or only this style or action")
                                .orLeftOut())
                        .onlyReading().doing(this::describeDialect),
                Tool.named("match", "Check a block against a dialect", """
                        Reads a block as the dialect does, without showing it, and says what each part was read as, or \
                        the line where it stops and why. A parenthesis in a layout is run, as VIEW runs it.""")
                        .taking(Argument.oneOf("name", "Which dialect", "layout", "draw", "shape", "text"))
                        .taking(Argument.text("code", "What is in the block, with its lines as they are in the file"))
                        .taking(Argument.oneOf("in", "app, to use the words the app has set, or session. In the app if "
                                + "it is stopped, when left out", APP, SESSION).orLeftOut())
                        .doing(this::match));
    }

    private List<Tool> listAsAllowed() {
        return list().stream().map(tool -> Optional.ofNullable(NEEDED.get(tool.name()))
                .map(ability -> tool.unless(given -> explainRefusal(ability, tool.name().equals(NEW_APP)
                        ? newestFolder : given.text("folder").map(this::findFolder).orElse(newestFolder))))
                .orElse(tool)).toList();
    }

    private static Optional<String> explainRefusal(Ability wanted, Path folder) {
        try {
            return AiSettings.readFrom(folder).explainRefusal(wanted);
        } catch (ToolFailed unreadable) {
            return Optional.of(unreadable.getMessage());
        }
    }

    private Path findFolder(String named) {
        return here.resolve(named).normalize();
    }

    private static Wait readWait(Message given) {
        return new Wait(given.text("until"), Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT)));
    }

    private static int readCall(Message given) {
        return given.number("call").orElse(NEWEST_CALL);
    }

    private AppInHand requireApp() {
        return requireAppInUse().app();
    }

    private synchronized AppInUse requireAppInUse() {
        return inUse.orElseThrow(() -> new ToolFailed("no app is running: run_app starts one"));
    }

    private synchronized void tell(String what) {
        findApp().ifPresent(app -> app.noteWork(what));
    }

    private <T> T telling(String what, Supplier<T> work) {
        tell(what);
        try {
            return work.get();
        } catch (ToolFailed failed) {
            tell("failed: " + failed.getMessage().lines().findFirst().orElse(""));
            throw failed;
        }
    }

    private Optional<AppInHand> findApp() {
        return inUse.map(AppInUse::app);
    }

    private String test(Message given) {
        Optional<ServiceApp> serviceApp = serviceApp();
        if (serviceApp.isPresent()) {
            return serviceApp.get().test(given.text("file").map(this::findFile), given,
                    Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT_FOR_TESTS)));
        }
        AppInUse used = requireAppInUse();
        TestReport tested = telling("runs the tests", () -> used.test(new Asked(given.text("file"), given.text("name"),
                TimeLimit.startingNow(Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT_FOR_TESTS))))));
        tell(tested.describeCounts());
        String report = tested.describe()
                + (tested.hasRunOutOfTime() ? "\n\n" + TestReport.HOW_TO_GIVE_MORE_TIME : "");
        return NewestSave.describe(used.app().folder()).map(since -> report + "\n\nThis was " + since + ".")
                .orElse(report);
    }

    private ToolAnswer seeApp(Message given) {
        Optional<Integer> window = given.number("window").stream().boxed().findFirst();
        boolean picture = !given.text("picture").equals(Optional.of(NO));
        return connectService().map(client -> client.seeApp(window, picture))
                .orElseGet(() -> telling("looks at the windows", () -> requireAppInUse().see(window, picture)));
    }

    private String useApp(Message given) {
        Optional<String> steps = given.text("steps");
        Duration longest = Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT_FOR_STEPS));
        return connectService().map(client -> client.useApp(steps, longest))
                .orElseGet(() -> telling(steps.map(source -> "uses the app: " + source)
                        .orElse("does the steps of the run before again"), () -> requireAppInUse().use(steps, longest)));
    }

    private String runApp(Message given) {
        Path folder = findFolder(given.text("folder").orElse(""));
        if (!Files.isRegularFile(folder.resolve("app.reb"))) {
            throw new ToolFailed("there is no app.reb in " + folder + ", so it is not an app's folder");
        }
        AppInHand begun;
        List<AskedBreakpoint> asked;
        synchronized (this) {
            if (inUse.isPresent() || service.filter(client -> !client.isFor(folder)).isPresent()) {
                closeApp();
            }
            newestFolder = folder;
            Optional<ServiceApp> serviceApp = serviceApp();
            if (serviceApp.isPresent()) {
                return serviceApp.get().run(given, readWait(given));
            }
            begun = AppInHand.open(folder, given.text("place"), given.text("device"), ourselves);
            inUse = Optional.of(new AppInUse(begun, new AppTester(folder, WhenAppStops.LEAVE_IT_THERE)));
            asked = List.copyOf(breakpoints);
        }
        String standing = begun.begin(asked, given.text("stop_at_errors").orElse(""), readWait(given));
        begun.noteWork("works on this app");
        return begun.isOurs() ? standing
                : "The app was open already, " + begun.place().describe() + ", so this is that one.\n\n" + standing;
    }

    private synchronized String stopApp(Message given) {
        Optional<ServiceApp> serviceApp = serviceApp();
        if (serviceApp.isPresent()) {
            String result = serviceApp.get().stop();
            closeApp();
            return result;
        }
        boolean isOurs = requireApp().isOurs();
        closeApp();
        return isOurs ? "The app is stopped."
                : "The app goes on, because it was open before run_app was asked for it. run_app takes it up again.";
    }

    private void closeApp() {
        service.ifPresent(LocalService::close);
        service = Optional.empty();
        inUse.ifPresent(AppInUse::close);
        inUse = Optional.empty();
    }

    private Path findFile(String named) {
        return findApp().map(AppInHand::folder).orElse(newestFolder).resolve(named).normalize();
    }

    private synchronized String setBreakpoint(Message given) {
        Path file = findFile(given.text("file").orElseThrow());
        int line = given.number("line").orElseThrow();
        Optional<ServiceApp> serviceApp = serviceApp();
        if (serviceApp.isPresent()) {
            return serviceApp.get().setBreakpoint(file, line, given);
        }
        if (!Files.isRegularFile(file)) {
            throw new ToolFailed("there is no " + file);
        }
        breakpoints.removeIf(each -> each.file().equals(file) && each.line() == line);
        breakpoints.add(new AskedBreakpoint(file, line, given.text("condition"), given.text("message")));
        String place = given.text("file").orElseThrow() + " line ";
        if (inUse.isEmpty()) {
            return "It is kept, and the app will have it at " + place + line + " when it runs.";
        }
        tell("sets a breakpoint: " + place + line);
        Message standing = requireApp().setBreakpoints(file, breakpoints).getLast();
        return standing.isSet("verified")
                ? "It stands at " + place + standing.number("line").orElse(line) + "."
                : "It does not stand: " + standing.text("message").orElse("");
    }

    private synchronized String clearBreakpoints(Message given) {
        Optional<Path> file = given.text("file").map(this::findFile);
        Optional<ServiceApp> serviceApp = serviceApp();
        if (serviceApp.isPresent()) {
            return serviceApp.get().clearBreakpoints(file, given.number("line").stream().boxed().findFirst());
        }
        List<AskedBreakpoint> cleared = breakpoints.stream()
                .filter(each -> file.isEmpty() || each.file().equals(file.get()))
                .filter(each -> given.number("line").orElse(each.line()) == each.line()).toList();
        breakpoints.removeAll(cleared);
        tell("takes breakpoints away: " + cleared.size());
        findApp().ifPresent(running -> cleared.stream().map(AskedBreakpoint::file).distinct()
                .forEach(each -> running.setBreakpoints(each, breakpoints)));
        return breakpoints.isEmpty() ? "There are no breakpoints now." : "Left: " + String.join(", ",
                breakpoints.stream().map(each -> each.file().getFileName() + " line " + each.line()).toList());
    }

    private String evaluate(Message given) {
        String code = given.text("code").orElseThrow();
        Duration longest = Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT_FOR_CODE));
        Optional<LocalService> connected = connectService();
        if (connected.isPresent()) {
            return connected.get().evaluate(code, given.text("in"), readCall(given), longest);
        }
        String where = given.text("in").orElseGet(() -> isAppStopped() ? APP : SESSION);
        if (where.equals(SESSION)) {
            return openSession().evaluate(code, longest);
        }
        AppInHand running = requireApp();
        return telling("runs code: " + code, () -> running.isStopped()
                ? running.evaluate(code, readCall(given), longest)
                : running.evaluateAsItRuns(code, longest));
    }

    private String makeApp(Message given) {
        Path folder = findFolder(given.text("folder").orElseThrow());
        Optional<ServiceApp> serviceApp = serviceApp();
        if (serviceApp.isPresent()) {
            return serviceApp.get().create(folder, given, readList(given, "platforms"));
        }
        List<String> words = new ArrayList<>(List.of("new"));
        given.text("title").ifPresent(title -> words.addAll(List.of("--title", title)));
        given.text("id").ifPresent(identity -> words.addAll(List.of("--id", identity)));
        words.addAll(platformSwitches(given));
        words.add(folder.toString());
        return new OwnCommand(ourselves, here).run(words, Duration.ofSeconds(USUAL_WAIT_FOR_PACKAGES));
    }

    private synchronized String packageApp(Message given) {
        Path folder = given.text("folder").map(this::findFolder).orElse(newestFolder);
        Duration longest = Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT_FOR_PACKAGES));
        boolean anotherApp = !folder.equals(newestFolder);
        Optional<LocalService> connected = anotherApp && inUse.isEmpty() ? LocalService.connect(folder) : connectService();
        if (connected.isPresent()) {
            LocalService client = connected.get();
            try {
                return new ServiceApp(client).packageApp(folder, readList(given, "platforms"), longest);
            } finally {
                if (anotherApp) {
                    client.close();
                }
            }
        }
        List<String> words = new ArrayList<>(List.of("package"));
        words.addAll(platformSwitches(given));
        words.add(folder.toString());
        return telling("packages the app", () -> new OwnCommand(ourselves, here).run(words, longest));
    }

    private static List<String> platformSwitches(Message given) {
        return readList(given, "platforms").stream().map(platform -> "--" + platform).toList();
    }

    private static List<String> readList(Message given, String name) {
        return given.text(name).stream().flatMap(COMMAS::splitAsStream)
                .map(String::strip).filter(word -> !word.isEmpty()).toList();
    }

    private String runScript(Message given) {
        Optional<Path> script = given.text("script").map(this::findFile);
        Optional<LocalService> connected = connectService();
        if (connected.isPresent()) {
            return connected.get().runScript(script, given.text("code"), given.text("folder").map(this::findFolder),
                    readList(given, "give"), Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT_FOR_CODE)));
        }
        String source = script.map(LlmsTools::readScript).or(() -> given.text("code"))
                .orElseThrow(() -> new ToolFailed("run_script needs script or code"));
        Path besides = script.map(Path::getParent).orElse(here);
        return new UntrustedScript(source, script.map(Path::getFileName).map(Path::toString).orElse("code"),
                given.text("folder").map(this::findFolder).orElse(besides), readList(given, "give"),
                Duration.ofSeconds(given.number("wait").orElse(USUAL_WAIT_FOR_CODE))).run(java);
    }

    private static String readScript(Path script) {
        try {
            return Files.readString(script);
        } catch (NoSuchFileException absent) {
            throw new ToolFailed("there is no " + script);
        } catch (IOException unreadable) {
            throw new ToolFailed(script + " could not be read: " + unreadable.getMessage());
        }
    }

    private synchronized boolean isAppStopped() {
        return findApp().filter(AppInHand::isStoppedInCode).isPresent();
    }

    private synchronized AskingSession openSession() {
        if (session.filter(AskingSession::isAlive).isEmpty()) {
            session.ifPresent(AskingSession::close);
            session = Optional.of(new AskingSession(java, findApp().map(AppInHand::folder).orElse(here)));
        }
        return session.get();
    }

    private String describeWord(Message given) {
        String name = given.text("name").orElseThrow().strip();
        if (!ONE_WORD.matcher(name).matches()) {
            throw new ToolFailed("name is one word, such as append");
        }
        String said = describeInLanguage(name);
        return KnownExtensions.describe(name).map(extension -> extension + "\n\n" + said).orElse(said);
    }

    private String describeInLanguage(String name) {
        Optional<LocalService> connected = connectService();
        if (connected.isPresent()) {
            return connected.get().describeWord(name);
        }
        String said = COLOUR.matcher(evaluate(Message.empty().with("code", HELP_AND_ORIGIN.formatted(name))))
                .replaceAll("").strip();
        return said.endsWith(OF_THE_LANGUAGE)
                ? said.substring(0, said.length() - OF_THE_LANGUAGE.length()).strip()
                        + "\n\n" + againstRebol.describeFunction(name)
                : said.substring(0, said.lastIndexOf("== ")).strip();
    }

    private synchronized Optional<LocalService> connectService() {
        if (inUse.isPresent()) {
            return Optional.empty();
        }
        if (service.filter(LocalService::isConnected).isEmpty()) {
            service.ifPresent(LocalService::close);
            service = LocalService.connect(newestFolder);
        }
        return service;
    }

    private Optional<ServiceApp> serviceApp() {
        return connectService().map(ServiceApp::new);
    }

    private synchronized String checkApp(Message given) {
        Wait wait = readWait(given);
        return service.filter(LocalService::isConnected).map(ServiceApp::new)
                .map(app -> app.check(wait)).orElseGet(() -> requireApp().check(wait));
    }

    private String resumeApp(Message given) {
        String how = given.text("how").orElseThrow();
        Wait wait = readWait(given);
        return serviceApp().map(app -> app.resume(how, wait))
                .orElseGet(() -> telling("lets the app go: " + how, () -> requireApp().resume(how, wait)));
    }

    private String look(Message given) {
        int call = readCall(given);
        Optional<String> value = given.text("value");
        return serviceApp().map(app -> app.look(call, value)).orElseGet(() -> requireApp().look(call, value));
    }

    private String describeDialect(Message given) {
        String name = given.text("name").orElseThrow();
        Optional<String> command = given.text("command");
        return connectService().map(client -> client.describeDialect(name, command))
                .orElseGet(() -> describeDialect(name, command));
    }

    public String describeDialect(String name, Optional<String> commandName) {
        Optional<String> asked = commandName.map(String::strip);
        DialectNotes notes = DialectNotes.read(name);
        Duration longest = Duration.ofSeconds(USUAL_WAIT_FOR_CODE);
        if (name.equals(LAYOUT)) {
            LayoutWords words = LayoutWords.read(openLayoutSession().evaluate(Resource.read("layout-words.txt"), longest));
            return asked.map(command -> words.describeCommand(command, notes)).orElseGet(() -> words.describe(notes));
        }
        Map<String, String> types = DialectNotes.readTypes(openSession().evaluate(
                TYPES_OF_DIALECT.formatted(name.equals("shape") ? "draw" : name), longest));
        return asked.map(command -> notes.describeCommand(command, types)).orElseGet(() -> notes.describe(types));
    }

    private String match(Message given) {
        String name = given.text("name").orElseThrow();
        Optional<LocalService> connected = connectService();
        if (connected.isPresent()) {
            return connected.get().checkDialect(name, given.text("code").orElseThrow(), given.text("in"));
        }
        MatchedBlock matched = new MatchedBlock(name, given.text("code").orElseThrow());
        boolean isInApp = given.text("in").map(APP::equals).orElseGet(this::isAppStopped);
        return matched.describe(name.equals(LAYOUT) && !isInApp
                ? openLayoutSession().evaluate(matched.writeCode(), Duration.ofSeconds(USUAL_WAIT_FOR_CODE))
                : evaluate(Message.empty().with("code", matched.writeCode()).with("in", isInApp ? APP : SESSION)));
    }

    private synchronized AskingSession openLayoutSession() {
        if (layoutSession.filter(AskingSession::isAlive).isEmpty()) {
            layoutSession.ifPresent(AskingSession::close);
            layoutSession = Optional.of(new AskingSession(java, here, "--screen=window"));
        }
        return layoutSession.get();
    }

    @Override
    public synchronized void close() {
        closeApp();
        session.ifPresent(AskingSession::close);
        session = Optional.empty();
        layoutSession.ifPresent(AskingSession::close);
        layoutSession = Optional.empty();
    }
}
