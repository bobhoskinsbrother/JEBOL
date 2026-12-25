package org.jebol.dev;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;

final class AppOnPhone implements AutoCloseable {

    private static final String ACTIVITY = "org.jebol.android.JebolActivity";
    private static final String SERVER_EXTRA = "dev-server";
    private static final String RESTART_EXTRA = "restart";
    private static final String PROBLEM_ACTION = "org.jebol.android.DEV_PROBLEM";
    private static final String PROBLEM_EXTRA = "problem";
    private static final String ANOTHER_KEY = "INSTALL_FAILED_UPDATE_INCOMPATIBLE";
    private static final String SERVER_MISSED = "no dev server is there, so this is the app that was installed";
    private static final String LOGCATS_OWN = "logcat: ";
    private static final String DEBUG_FOLDERS_EXTRA = "debug-folders";
    private static final String DEBUG_START_EXTRA = "debug-start";
    private static final String DEBUG_SOCKET = "localabstract:jebol-debug-";
    private static final String DEBUGGER_LISTENS = "an editor can debug this app";
    private static final int ANY_FREE_PORT = 0;

    private final DeviceTool adb;
    private final AttachedPhone phone;
    private final String identity;
    private OptionalInt portOnPhone = OptionalInt.empty();
    private int portHere;
    private Optional<CarriedDebugger> debugger = Optional.empty();
    private boolean isStartOwed;
    private boolean hasRetried;
    private Optional<PhoneLog> log = Optional.empty();
    private volatile boolean isClosed;

    private record CarriedDebugger(int portHere, DebuggedOnPhone run) {

        private void connect() {
            run.connect(portHere);
        }

        private void connectAgain() {
            run.connectAgain(portHere);
        }
    }

    AppOnPhone(DeviceTool adb, AttachedPhone phone, String identity) {
        this.adb = adb;
        this.phone = phone;
        this.identity = identity;
    }

    void install(Path made) {
        try {
            ask("install", "-r", made.toString());
        } catch (ToolRefused refused) {
            String key = refused.getMessage().contains(ANOTHER_KEY)
                    ? "\nThe one there was signed with another key. Uninstalling it lets this one in, and deletes what it has saved."
                    : "";
            throw new ToolRefused(made + " was not installed on " + phone.describe() + ": "
                    + refused.getMessage() + key);
        }
    }

    synchronized int carryPort(int served) {
        portHere = served;
        int given = Integer.parseInt(ask("reverse", "tcp:0", "tcp:" + served).strip());
        portOnPhone = OptionalInt.of(given);
        return given;
    }

    synchronized void carryDebugger(DebuggedOnPhone run) {
        try {
            debugger = Optional.of(
                    new CarriedDebugger(Integer.parseInt(forwardDebugger(ANY_FREE_PORT).strip()), run));
        } catch (ToolRefused refused) {
            throw new ToolRefused("the debugger cannot be carried to " + phone.describe() + ": "
                    + refused.getMessage());
        }
    }

    private String forwardDebugger(int port) {
        return ask("forward", "tcp:" + port, DEBUG_SOCKET + identity);
    }

    synchronized void open() {
        log = Optional.of(new PhoneLog(findUser(), ask("shell", "date", "+%s.%3N").strip()));
        launch("-S");
    }

    synchronized void startAgain() {
        hasRetried = false;
        oweStart();
    }

    private void oweStart() {
        isStartOwed = true;
        reachPhone();
    }

    private synchronized void retryIfServerWasMissed(String printed) {
        if (printed.equals(SERVER_MISSED) && !hasRetried) {
            hasRetried = true;
            oweStart();
        }
    }

    void showProblem(String problem) {
        succeeds("shell", "am", "broadcast", "-a", PROBLEM_ACTION, "-p", identity,
                "--es", PROBLEM_EXTRA, quoteForShell(problem));
    }

    void runUntilClosed(Consumer<String> say) {
        try {
            while (!isClosed) {
                followLog(say);
                carryOnWhenBack(say);
            }
        } catch (ToolRefused refused) {
            if (!isClosed) {
                throw refused;
            }
        }
    }

    private void carryOnWhenBack(Consumer<String> say) {
        boolean isAway = !isAttached() && !isClosed;
        if (isAway) {
            say.accept(describe() + " has gone. The app runs on there, and this waits for the phone.");
        }
        awaitReturn();
        if (isAway && !isClosed) {
            say.accept(describe() + " is back.");
        }
    }

    private void followLog(Consumer<String> say) {
        PhoneLog followed = log.orElseThrow();
        List<String> complaints = new ArrayList<>();
        adb.follow(address("shell", "logcat", "-v", "epoch", "-v", "uid", "-T", followed.resume(),
                "-s", "jebol:V", "AndroidRuntime:E"), line -> {
            if (line.startsWith(LOGCATS_OWN)) {
                complaints.add(line);
            }
            followed.hear(line).ifPresent(printed -> {
                if (debugger().isPresent() && printed.equals(DEBUGGER_LISTENS)) {
                    debugger().get().connect();
                    return;
                }
                say.accept(printed);
                retryIfServerWasMissed(printed);
            });
        });
        if (!complaints.isEmpty() && isAttached()) {
            throw new ToolRefused("the log of " + phone.describe() + " cannot be read: "
                    + String.join("\n", complaints));
        }
    }

    private synchronized Optional<CarriedDebugger> debugger() {
        return debugger;
    }

    private boolean isAttached() {
        return succeeds("get-state");
    }

    private void awaitReturn() {
        boolean isBack = false;
        while (!isBack && !isClosed) {
            ask("wait-for-device");
            isBack = reachPhone();
        }
        debugger().ifPresent(CarriedDebugger::connectAgain);
    }

    String describe() {
        return phone.describe();
    }

    @Override
    public void close() {
        isClosed = true;
        givePortBack();
        adb.close();
    }

    private synchronized boolean reachPhone() {
        if (portOnPhone.isEmpty()) {
            return false;
        }
        try {
            ask("reverse", "tcp:" + portOnPhone.getAsInt(), "tcp:" + portHere);
            debugger.ifPresent(carried -> forwardDebugger(carried.portHere()));
            if (isStartOwed) {
                launch("--activity-clear-top", "--activity-single-top", "--ez", RESTART_EXTRA, "true");
                isStartOwed = false;
            }
            return true;
        } catch (ToolRefused refused) {
            if (isAttached()) {
                throw refused;
            }
            return false;
        }
    }

    private synchronized void givePortBack() {
        portOnPhone.ifPresent(port -> succeeds("reverse", "--remove", "tcp:" + port));
        portOnPhone = OptionalInt.empty();
        debugger.ifPresent(carried -> {
            carried.run().close();
            succeeds("forward", "--remove", "tcp:" + carried.portHere());
        });
        debugger = Optional.empty();
    }

    private void launch(String... how) {
        List<String> command = new ArrayList<>(List.of("shell", "am", "start", "-a", "android.intent.action.MAIN",
                "-c", "android.intent.category.LAUNCHER", "-n", identity + "/" + ACTIVITY,
                "--ei", SERVER_EXTRA, Integer.toString(portOnPhone.orElseThrow())));
        debugger.ifPresent(carried -> command.addAll(List.of("--es", DEBUG_FOLDERS_EXTRA,
                quoteForShell(String.join("\n", carried.run().foldersHere())),
                "--ei", DEBUG_START_EXTRA, Integer.toString(carried.run().newestStart()))));
        command.addAll(List.of(how));
        ask(command.toArray(String[]::new));
    }

    private static String quoteForShell(String text) {
        return "'" + text.replace("'", "'\\''") + "'";
    }

    private String findUser() {
        String named = "package:" + identity + " uid:";
        return ask("shell", "pm", "list", "packages", "-U", "--user", "current", identity).lines()
                .filter(line -> line.startsWith(named)).findFirst()
                .map(line -> line.substring(named.length()).strip())
                .orElseThrow(() -> new ToolRefused(identity + " is not on " + phone.describe()));
    }

    private boolean succeeds(String... arguments) {
        try {
            ask(arguments);
            return true;
        } catch (ToolRefused refused) {
            return false;
        }
    }

    private String ask(String... arguments) {
        return adb.run(address(arguments));
    }

    private List<String> address(String... arguments) {
        List<String> addressed = new ArrayList<>(List.of("-s", phone.serial()));
        addressed.addAll(List.of(arguments));
        return addressed;
    }
}
