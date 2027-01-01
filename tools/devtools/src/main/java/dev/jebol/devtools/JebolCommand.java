package dev.jebol.devtools;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

public final class JebolCommand {

    private static final String JEBOL = "dev.jebol.adapter.cli.JebolLauncher";
    private static final String DEVTOOLS_JAR = "jebol-devtools.jar";
    private static final Set<String> HELP = Set.of("--help", "-?");

    private JebolCommand() {
    }

    public static void main(String[] arguments) throws Throwable {
        List<String> words = List.of(arguments);
        if (isForDevtools(Path.of("").toAbsolutePath(), words)) {
            DevtoolsCommand.runThenExit(words, StartedAs.jebol(findDevtoolsJar()));
        } else if (words.size() == 1 && HELP.contains(words.getFirst())) {
            System.exit(printHelp(words.getFirst()));
        } else {
            startJebol(arguments);
        }
    }

    static boolean isForDevtools(Path here, List<String> words) {
        return !words.isEmpty() && DevtoolsCommand.hasCommand(words.getFirst()) && !isScriptOrApp(here, words.getFirst());
    }

    private static boolean isScriptOrApp(Path here, String word) {
        try {
            Path named = here.resolve(word);
            return Files.isRegularFile(named) || Files.isRegularFile(named.resolve(AppReb.FILE));
        } catch (InvalidPathException notAPath) {
            return false;
        }
    }

    private static int printHelp(String asked) throws IOException, InterruptedException {
        int status = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"), JEBOL, asked)
                .inheritIO().start().waitFor();
        System.out.println();
        System.out.println(DevtoolsCommand.describeUsage("jebol"));
        return status;
    }

    private static void startJebol(String[] arguments) throws Throwable {
        try {
            Class.forName(JEBOL).getMethod("main", String[].class).invoke(null, (Object) arguments);
        } catch (InvocationTargetException failedInside) {
            throw failedInside.getCause();
        }
    }

    private static Path findDevtoolsJar() {
        return Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator)).map(Path::of)
                .filter(entry -> entry.endsWith(DEVTOOLS_JAR)).findFirst()
                .orElseThrow(() -> new IllegalStateException(DEVTOOLS_JAR + " is not beside jebol.jar"))
                .toAbsolutePath().normalize();
    }
}
