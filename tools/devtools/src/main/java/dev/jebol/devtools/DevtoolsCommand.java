package dev.jebol.devtools;

import dev.jebol.devtools.llm.Ability;
import dev.jebol.devtools.llm.AgainstRebol;
import dev.jebol.devtools.llm.AiSettings;
import dev.jebol.devtools.llm.ConnectingFile;
import dev.jebol.devtools.llm.LlmsTools;
import dev.jebol.devtools.llm.MatchedBlock;
import dev.jebol.devtools.llm.TestedApp;
import dev.jebol.devtools.llm.ToolFailed;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class DevtoolsCommand {

    private static final String USAGE = """
            usage: java -jar jebol-devtools.jar new folder [--title "My App"] [--id com.example.myapp] [platforms]
                   java -jar jebol-devtools.jar open [--screen=window | --screen=web] [--port number] [folder]
                   java -jar jebol-devtools.jar start-service
                   java -jar jebol-devtools.jar service-request [arguments] [--rebol]
                   java -jar jebol-devtools.jar run [--web | --android | --ios | --screen=web] [--device name]
                                                    [--port number] [--page-port number]
                                                    [--debug-port number [--with-editor]] [folder]
                   java -jar jebol-devtools.jar test [--web | --android | --ios] [--device name]
                                                     [--file name] [--name "one test"] [--within seconds]
                                                     [--results file] [folder]
                   java -jar jebol-devtools.jar package [platforms] [--brew] [--apt] [--winget] [--service]
                                                        [--release] [--check] [folder]
                   java -jar jebol-devtools.jar ai [--on [--only run,debug,code,use,test,package] | --off] [folder]
                   java -jar jebol-devtools.jar mcp
                   java -jar jebol-devtools.jar manual [page]
                   java -jar jebol-devtools.jar describe-dialect name [command]
                   java -jar jebol-devtools.jar compare-word name
                   java -jar jebol-devtools.jar version
              new       write an app that runs, in a new or empty folder
              open      open the workbench on the local dev tools service
              service-request  use the name of a request, such as set-breakpoint main.reb 12 or get-changes
              run        run the app and start it again as its files are saved: in a window, or on a page over SSH
              --page-port  choose the screen's port for run, from 0 to 65535
              test       run the app's tests, the scripts in its folder tests, in the app as it runs
              package    make what is given to other people, in the app's build/jebol
              ai         let an LLM work on the app, all of it or only what is named, or not; or say what is chosen
              mcp        be the tools of an LLM, whose program starts this
              manual     print the guide as text, or one page of it, such as language/dialects
              describe-dialect  print a dialect's commands and examples, or just one command
              compare-word  compare a language function with Rebol's
              version    say which release of JEBOL this is
              platforms  --linux --mac --windows --web --android --ios, and --desktop for the first three
                         new: those the app is for, or all of them
                         package: those to make, or each the app has a folder for that this machine can make
              managers   --brew --apt --winget, made only when named: the app as a command that Homebrew, APT
                         or WinGet installs
              folder     the app's, or the one this is run in""";

    private static final Set<String> COMMANDS = Set.of("new", "open", "start-service", "request", "run", "test", "package",
            "ai", "mcp", "manual", "describe-dialect", "describe-match", "compare-word", "version", "help");
    private static final String ALL_DESKTOPS = "--desktop";
    private static final String SERVICE = "--service";
    private static final Map<String, Packaging> PACKAGE_MANAGERS = Map.of("--brew", Packaging.BREW,
            "--apt", Packaging.APT, "--winget", Packaging.WINGET);
    private static final String RELEASE = "--release";
    private static final String CHECK = "--check";
    private static final String TITLE = "--title";
    private static final String IDENTITY = "--id";
    private static final String WEB = "--web";
    private static final String ANDROID = "--android";
    private static final String IOS = "--ios";
    private static final String SCREEN = "--screen";
    private static final String PORT = "--port";
    private static final String PAGE_PORT = "--page-port";
    private static final String DEBUG_PORT = "--debug-port";
    private static final String WITH_EDITOR = "--with-editor";
    private static final String DEVICE = "--device";
    private static final String ONLY_FILE = "--file";
    private static final String ONLY_NAME = "--name";
    private static final String WITHIN = "--within";
    private static final String RESULTS = "--results";
    private static final String ON = "--on";
    private static final String OFF = "--off";
    private static final String ONLY_ABILITIES = "--only";
    private static final Map<String, String> PLACES_TO_TEST = Map.of(WEB, "page", ANDROID, "android", IOS, "ios");
    private static final Set<Platform> DESKTOPS = EnumSet.of(Platform.LINUX, Platform.MACOS, Platform.WINDOWS);
    private static final Map<String, Platform> PLATFORMS = nameEachPlatform();
    private static final String WRAPPER = "runtime/gradle";
    private static final int REFUSED = 1;
    private static final String STATUS_FILE = "jebol.status";
    private static final String SERVICE_MANAGED = "jebol.devtools.managed";

    private final Path here;
    private final PrintStream out;
    private final PrintStream err;
    private final StartedAs startedAs;

    DevtoolsCommand(Path here, PrintStream out, PrintStream err) {
        this(here, out, err, StartedAs.jar(findJava(), findThisJar()));
    }

    private DevtoolsCommand(Path here, PrintStream out, PrintStream err, StartedAs startedAs) {
        this.here = here;
        this.out = out;
        this.err = err;
        this.startedAs = startedAs;
    }

    public static void main(String[] arguments) {
        runThenExit(List.of(arguments), StartedAs.jar(findJava(), findThisJar()));
    }

    static void runThenExit(List<String> arguments, StartedAs startedAs) {
        System.setProperty("java.awt.headless", "true");
        int status = REFUSED;
        try {
            status = new DevtoolsCommand(Path.of("").toAbsolutePath(), System.out, System.err, startedAs)
                    .run(arguments);
        } catch (RuntimeException | Error unexpected) {
            unexpected.printStackTrace();
        }
        String asked = System.getProperty(STATUS_FILE);
        if (asked != null) {
            writeStatus(Path.of(asked), status);
        }
        System.exit(status);
    }

    static boolean hasCommand(String word) {
        return COMMANDS.contains(word) || TerminalRequest.hasRequest(word);
    }

    static String describeUsage(String typed) {
        String narrower = " ".repeat(StartedAs.DEVTOOLS_JAR.length() - typed.length());
        return USAGE.lines().map(line -> line.strip().startsWith("[") ? line.substring(narrower.length()) : line)
                .collect(Collectors.joining("\n")).replace(StartedAs.DEVTOOLS_JAR, typed);
    }

    private static void writeStatus(Path file, int status) {
        System.out.flush();
        System.err.flush();
        Path beside = file.resolveSibling(file.getFileName() + ".new");
        try {
            Files.writeString(beside, String.valueOf(status));
            Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    private static Map<String, Platform> nameEachPlatform() {
        Map<String, Platform> named = new LinkedHashMap<>();
        named.put("--linux", Platform.LINUX);
        named.put("--mac", Platform.MACOS);
        named.put("--windows", Platform.WINDOWS);
        named.put(WEB, Platform.WEB);
        named.put(ANDROID, Platform.ANDROID);
        named.put(IOS, Platform.IOS);
        return named;
    }

    int run(List<String> arguments) {
        try {
            String command = arguments.isEmpty() ? "" : arguments.getFirst();
            List<String> words = arguments.stream().skip(1).toList();
            switch (command) {
                case "new" -> writeNewApp(words);
                case "open" -> openWorkbench(words);
                case "start-service" -> Workbench.startService(findJava(), startedAs.jar());
                case "request" -> {
                    if (words.isEmpty()) {
                        throw new PackagingRefused("give the service request after request");
                    }
                    return TerminalRequest.run(findJava(), startedAs.jar(), here, words.getFirst(),
                            words.subList(1, words.size()), out);
                }
                case "run" -> runApp(words);
                case "test" -> {
                    return testApp(words) ? 0 : REFUSED;
                }
                case "package" -> makePackages(words);
                case "ai" -> chooseForLlm(words);
                case "mcp" -> serveLlm();
                case "manual" -> printManual(words);
                case "describe-dialect" -> printDialect(words);
                case "describe-match" -> printMatch(words);
                case "compare-word" -> {
                    if (words.size() != 1) {
                        throw new PackagingRefused("give one function name");
                    }
                    new PrintStream(out, true, StandardCharsets.UTF_8).println(
                            new AgainstRebol().describeFunction(words.getFirst()));
                }
                case "version", "--version" -> out.println("JEBOL " + release() + ", a port of Rebol "
                        + DevtoolsCommand.class.getPackage().getSpecificationVersion());
                case "--help", "-h", "help" -> out.println(describeUsage(startedAs.inUsage()));
                default -> {
                    return TerminalRequest.run(findJava(), startedAs.jar(), here, command, words, out);
                }
            }
            return 0;
        } catch (MisusedCommand misused) {
            err.println(misused.describeWith(describeUsage(startedAs.inUsage())));
            return REFUSED;
        } catch (PackagingRefused | ToolFailed refused) {
            err.println(refused.getMessage());
            return REFUSED;
        }
    }

    private void openWorkbench(List<String> words) {
        CommandWords given = CommandWords.read(words, Set.of(), Set.of(SCREEN, PORT));
        Workbench.open(findJava(), startedAs.jar(), given.folder().map(here::resolve)
                        .or(() -> Files.isRegularFile(here.resolve("app.reb")) ? Optional.of(here) : Optional.empty()),
                given.valueOf(SCREEN), given.valueOf(PORT), out);
    }

    private void writeNewApp(List<String> words) {
        CommandWords given = CommandWords.read(words, platformSwitches(), Set.of(TITLE, IDENTITY));
        Path folder = here.resolve(given.folder().orElseThrow(() -> new PackagingRefused(
                "name the folder to write the app in: " + startedAs.inUsage() + " new my-app")));
        Set<Platform> named = EnumSet.noneOf(Platform.class);
        PLATFORMS.forEach((name, platform) -> {
            if (given.has(name) || given.has(ALL_DESKTOPS) && DESKTOPS.contains(platform)) {
                named.add(platform);
            }
        });
        NewApp app = NewApp.in(folder, given.valueOf(TITLE), given.valueOf(IDENTITY),
                named.isEmpty() ? EnumSet.allOf(Platform.class) : named);
        app.write();
        out.print(app.describeNextSteps(startedAs.typed()));
    }

    private void runApp(List<String> words) {
        CommandWords given = CommandWords.read(words, Set.of(WEB, ANDROID, IOS, WITH_EDITOR),
                Set.of(SCREEN, PORT, PAGE_PORT, DEBUG_PORT, DEVICE));
        Optional<String> screen = given.valueOf(SCREEN);
        if (!given.has(WEB) && !given.has(ANDROID) && !given.has(IOS)) {
            screen = screen.or(() -> Optional.of(Workbench.defaultScreen()));
        }
        PlaceToRun where = new PlaceToRun(given.has(WEB), given.has(ANDROID), given.has(IOS), screen,
                given.valueOf(PORT), given.valueOf(DEBUG_PORT), given.has(WITH_EDITOR), given.valueOf(DEVICE));
        Platform place = where.choose(false);
        int pagePort = Workbench.pagePort(given.valueOf(PAGE_PORT), screen.orElse(""), PAGE_PORT);
        Workshop workshop = openWorkshop(given, false);
        if (place == Platform.ANDROID || place == Platform.IOS) {
            Packaging.forPlatform(place).in(workshop).make();
        }
        new AppRun(workshop, where).runUntilStopped(pagePort,
                Boolean.getBoolean(SERVICE_MANAGED) || where.debugPort().isEmpty() ? null : startedAs.jar());
    }

    private boolean testApp(List<String> words) {
        CommandWords given = CommandWords.read(words, Set.of(WEB, ANDROID, IOS),
                Set.of(DEVICE, ONLY_FILE, ONLY_NAME, WITHIN, RESULTS));
        List<String> places = PLACES_TO_TEST.entrySet().stream().filter(place -> given.has(place.getKey()))
                .map(Map.Entry::getValue).toList();
        if (places.size() > 1) {
            throw new PackagingRefused("test the app in one place at a time");
        }
        Optional<Duration> within = given.valueOf(WITHIN).map(DevtoolsCommand::readSeconds);
        Path app = findAppNamed(given);
        try {
            List<String> testRunner = List.of(findJava(), "-D" + SERVICE_MANAGED + "=true", "-jar", startedAs.jar().toString());
            return new TestedApp(app, places.stream().findFirst(), given.valueOf(DEVICE), testRunner, out::println)
                    .test(given.valueOf(ONLY_FILE), given.valueOf(ONLY_NAME), within,
                            given.valueOf(RESULTS).map(here::resolve));
        } catch (TestedApp.Refused refused) {
            throw new PackagingRefused(refused.getMessage());
        }
    }

    private static Duration readSeconds(String given) {
        if (!given.matches("\\d{1,6}")) {
            throw new PackagingRefused(WITHIN + " takes a whole number of seconds, not " + given);
        }
        return Duration.ofSeconds(Long.parseLong(given));
    }

    private void chooseForLlm(List<String> words) {
        CommandWords given = CommandWords.read(words, Set.of(ON, OFF), Set.of(ONLY_ABILITIES));
        Path app = findAppNamed(given);
        if (given.has(ON) && given.has(OFF) || given.valueOf(ONLY_ABILITIES).isPresent() && !given.has(ON)) {
            throw new PackagingRefused(ON + ", with " + ONLY_ABILITIES + " or without, or " + OFF);
        }
        if (given.has(ON)) {
            new AiSettings(true, given.valueOf(ONLY_ABILITIES).map(DevtoolsCommand::readAbilities)
                    .orElseGet(() -> EnumSet.allOf(Ability.class))).writeTo(app);
            ConnectingFile.in(app).explainWhyNotWritten(startedAs.programForLlm()).ifPresent(err::println);
        } else if (given.has(OFF)) {
            AiSettings.turnedOffFor(app).writeTo(app);
        }
        out.println(AiSettings.describeFor(app));
    }

    private static Set<Ability> readAbilities(String written) {
        Set<Ability> named = EnumSet.noneOf(Ability.class);
        for (String word : written.split(",", -1)) {
            if (!word.isBlank()) {
                named.add(Ability.named(word.strip()).orElseThrow(() -> new PackagingRefused("there is no " + word
                        + " to turn on, only " + String.join(", ", Ability.words()))));
            }
        }
        return named;
    }

    private void makePackages(List<String> words) {
        Set<String> switches = new LinkedHashSet<>(platformSwitches());
        switches.addAll(List.of(SERVICE, RELEASE, CHECK));
        switches.addAll(PACKAGE_MANAGERS.keySet());
        CommandWords given = CommandWords.read(words, switches, Set.of());
        Workshop workshop = openWorkshop(given, given.has(RELEASE));
        workshop.readDeclaration();
        if (given.has(CHECK)) {
            out.println("app.reb is ready to package.");
            return;
        }
        Set<Packaging> named = EnumSet.noneOf(Packaging.class);
        PLATFORMS.forEach((name, platform) -> {
            if (given.has(name)) {
                named.add(Packaging.forPlatform(platform));
            }
        });
        if (given.has(ALL_DESKTOPS)) {
            named.add(Packaging.forPlatform(Platform.runningHere()));
        }
        PACKAGE_MANAGERS.forEach((name, packaging) -> {
            if (given.has(name)) {
                named.add(packaging);
            }
        });
        if (given.has(SERVICE)) {
            named.add(Packaging.serviceForThisMachine());
        }
        Set<Packaging> wanted = named.isEmpty() ? chooseWhatThisMachineCanMake(workshop.app()) : named;
        wanted.forEach(packaging -> packaging.in(workshop).make());
    }

    private Set<Packaging> chooseWhatThisMachineCanMake(Path app) {
        List<Platform> withFolder = Arrays.stream(Platform.values())
                .filter(platform -> Files.isDirectory(Projects.folderFor(app, platform))).toList();
        List<Platform> wanted = withFolder.isEmpty() ? List.of(Platform.values()) : withFolder;
        Set<Packaging> possible = EnumSet.noneOf(Packaging.class);
        for (Platform platform : wanted) {
            Packaging packaging = Packaging.forPlatform(platform);
            packaging.explainWhyNotHere().ifPresentOrElse(why -> out.println("left out: " + why),
                    () -> possible.add(packaging));
        }
        if (possible.isEmpty()) {
            throw new PackagingRefused("this machine can make none of the app's packages");
        }
        return possible;
    }

    private static Set<String> platformSwitches() {
        return Stream.concat(Stream.of(ALL_DESKTOPS), PLATFORMS.keySet().stream()).collect(Collectors.toSet());
    }

    private Path findAppNamed(CommandWords given) {
        Path app = here.resolve(given.folder().orElse("")).normalize();
        if (!Files.isRegularFile(app.resolve(AppReb.FILE))) {
            throw new PackagingRefused("there is no " + AppReb.FILE + " in " + app + ", so it is not an app's folder");
        }
        return app;
    }

    private Workshop openWorkshop(CommandWords given, boolean release) {
        Path app = findAppNamed(given);
        Path work = app.resolve("build/jebol");
        Path jdk = Path.of(System.getProperty("java.home"));
        return new Workshop(app, work, release, () -> jdk, () -> unpackGradle(work, jdk), new OwnPrograms(),
                out::println, err::println);
    }

    private static List<String> unpackGradle(Path work, Path jdk) {
        Path unpacked = work.resolve("gradle");
        Carried.copyFolder(WRAPPER, unpacked);
        return List.of(jdk.resolve("bin").resolve("java").toString(), "-jar",
                unpacked.resolve("wrapper/gradle-wrapper.jar").toString());
    }

    private void printManual(List<String> words) {
        Manual manual = Manual.carried();
        String text = CommandWords.read(words, Set.of(), Set.of()).folder().map(manual::read)
                .orElseGet(manual::readWhole);
        new PrintStream(out, true, StandardCharsets.UTF_8).println(text);
    }

    private void printMatch(List<String> words) {
        if (words.size() != 2) {
            throw new PackagingRefused("give a dialect and the folder containing the source and reading");
        }
        Path folder = here.resolve(words.getLast());
        try {
            MatchedBlock block = new MatchedBlock(words.getFirst(), Files.readString(folder.resolve("source.txt")));
            String description = block.describe(Files.readString(folder.resolve("reading.txt")));
            new PrintStream(out, true, StandardCharsets.UTF_8).println(description);
        } catch (IOException unreadable) {
            throw new PackagingRefused("Cannot read the dialect check: " + unreadable.getMessage());
        }
    }

    private void printDialect(List<String> words) {
        if (words.isEmpty() || words.size() > 2) {
            throw new PackagingRefused("give a dialect name and optionally one command");
        }
        try (LlmsTools tools = new LlmsTools(here, findJava(), startThisJar())) {
            String description = tools.describeDialect(words.getFirst(), words.stream().skip(1).findFirst());
            new PrintStream(out, true, StandardCharsets.UTF_8).println(description);
        }
    }

    private void serveLlm() {
        PrintStream answers = System.out;
        System.setOut(System.err);
        try (LlmsTools tools = new LlmsTools(here, findJava(), startThisJar())) {
            tools.serve(System.in, answers, release());
        } catch (IOException gone) {
            throw new PackagingRefused("the LLM's program has gone: " + gone.getMessage());
        }
    }

    private static String release() {
        return Optional.ofNullable(DevtoolsCommand.class.getPackage().getImplementationVersion()).orElse("unknown");
    }

    private static String findJava() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }

    private List<String> startThisJar() {
        return List.of(findJava(), "-jar", startedAs.jar().toString());
    }

    private static Path findThisJar() {
        String started = System.getProperty("java.class.path", "");
        return Path.of(started.endsWith(".jar") ? started : "jebol-devtools.jar").toAbsolutePath().normalize();
    }
}
