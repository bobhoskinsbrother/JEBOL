package dev.jebol.dev;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(30)
class AnAppIsRunOnThePhoneTest {

    private static final AttachedPhone PHONE = new AttachedPhone("1A2B3C4D", "Pixel 6");
    private static final String NOTES = "dev.jebol.example.notes";
    private static final Path PACKAGE = Path.of("notes-debug.apk");
    private static final int SERVED_ON = 4400;
    private static final String TO_PHONE = "-s 1A2B3C4D ";
    private static final String LAUNCH = TO_PHONE + "shell am start -a android.intent.action.MAIN"
            + " -c android.intent.category.LAUNCHER -n dev.jebol.example.notes/dev.jebol.android.JebolActivity"
            + " --ei dev-server 41000";
    private static final String RESTART = LAUNCH + " --activity-clear-top --activity-single-top --ez restart true";
    private static final String PORT_AGAIN = TO_PHONE + "reverse tcp:41000 tcp:4400";
    private static final String DEBUGGER_AGAIN =
            TO_PHONE + "forward tcp:52000 localabstract:jebol-debug-" + NOTES;
    private static final String WAIT = "wait-for-device";

    private final StandInAdb adb = new StandInAdb();
    private final List<String> said = new CopyOnWriteArrayList<>();
    private AppOnPhone app;

    private final class StandInAdb implements DeviceTool {

        private final List<String> asked = new CopyOnWriteArrayList<>();
        private final Deque<List<String>> logs = new ArrayDeque<>();
        private final Set<String> refused = ConcurrentHashMap.newKeySet();
        private final CountDownLatch isWaiting = new CountDownLatch(1);
        private final CountDownLatch closed = new CountDownLatch(1);
        private boolean waitsForEver;

        @Override
        public String run(List<String> arguments) {
            String written = String.join(" ", arguments);
            asked.add(written);
            refused.stream().filter(written::contains).findFirst().ifPresent(word -> {
                throw new ToolRefused("adb: refused " + word);
            });
            if (written.endsWith(WAIT) && waitsForEver) {
                waitUntilClosed();
            }
            if (written.contains("reverse tcp:0")) {
                return "41000\n";
            }
            if (written.contains("forward tcp:0")) {
                return "52000\n";
            }
            if (written.contains("date")) {
                return "1766521800.123\n";
            }
            return written.contains("pm list packages") ? listPackages(written.contains("--user current")) : "";
        }

        private String listPackages(boolean isForOneUser) {
            String cloned = isForOneUser ? "" : ",9510300";
            return "package:dev.jebol.example.notes.other uid:10301\n"
                    + "package:dev.jebol.example.notes uid:10300" + cloned + "\n";
        }

        private void waitUntilClosed() {
            isWaiting.countDown();
            try {
                closed.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            throw new ToolRefused("adb: ended while it waited");
        }

        @Override
        public void follow(List<String> arguments, Consumer<String> line) {
            asked.add(String.join(" ", arguments));
            if (logs.isEmpty()) {
                app.close();
                throw new ToolRefused("adb: ended while it followed");
            }
            logs.remove().forEach(line);
        }

        @Override
        public void close() {
            closed.countDown();
        }

        private long count(String request) {
            return asked.stream().filter(request::equals).count();
        }
    }

    @BeforeEach
    void name() {
        app = new AppOnPhone(adb, PHONE, NOTES);
    }

    private void open() {
        app.carryPort(SERVED_ON);
        app.open();
        adb.asked.clear();
    }

    private static String line(String time, String user, String tag, String text) {
        return "         " + time + " " + user + "  2414  2501 I " + tag + "   : " + text;
    }

    private static String printed(String time, String text) {
        return line(time, "10300", "jebol", text);
    }

    @Test
    @DisplayName("the package is installed over the one there, a free port of the phone's is carried here, and the app is opened afresh and told it")
    void opensTheApp() {
        app.install(PACKAGE);
        int onPhone = app.carryPort(SERVED_ON);
        app.open();

        assertThat(onPhone).isEqualTo(41000);
        assertThat(adb.asked).startsWith(
                TO_PHONE + "install -r notes-debug.apk",
                TO_PHONE + "reverse tcp:0 tcp:4400");
        assertThat(adb.asked).last().isEqualTo(LAUNCH + " -S");
    }

    @Test
    @DisplayName("a package the phone refuses is said with its reason, and the app that is there is left alone")
    void saysWhyItWasNotInstalled() {
        adb.refused.add("install");

        assertThatThrownBy(() -> app.install(PACKAGE)).isInstanceOf(ToolRefused.class)
                .hasMessageContaining("notes-debug.apk was not installed on 1A2B3C4D (Pixel 6)")
                .hasMessageContaining("adb: refused install");
        assertThat(adb.asked).noneMatch(asked -> asked.contains("uninstall"));
    }

    @Test
    @DisplayName("a changed file starts the app again where it is, over anything it had opened, with its port carried here first in case it was lost")
    void startsItAgain() {
        open();

        app.startAgain();

        assertThat(adb.asked).containsExactly(PORT_AGAIN, RESTART);
    }

    @Test
    @DisplayName("an app that says it found no server is started again, once until a file changes")
    void startsAgainAnAppThatMissedTheServer() {
        open();
        String missed = "no dev server is there, so this is the app that was installed";
        adb.logs.add(List.of(
                printed("1766521801.100", missed),
                printed("1766521802.100", missed),
                printed("1766521803.100", "a file is saved here"),
                printed("1766521804.100", missed),
                printed("1766521805.100", missed)));

        app.runUntilClosed(line -> {
            said.add(line);
            if (line.equals("a file is saved here")) {
                app.startAgain();
            }
        });

        assertThat(adb.count(RESTART)).isEqualTo(3);
        assertThat(said).hasSize(5);
    }

    private final class NotedConnections implements DebuggedOnPhone {

        private final List<String> foldersHere;
        private int newestStart;

        private NotedConnections(String... foldersHere) {
            this.foldersHere = List.of(foldersHere);
        }

        @Override
        public List<String> foldersHere() {
            return foldersHere;
        }

        @Override
        public int newestStart() {
            return newestStart;
        }

        @Override
        public void connect(int portHere) {
            said.add("connect " + portHere);
        }

        @Override
        public void connectAgain(int portHere) {
            said.add("connect again " + portHere);
        }

        @Override
        public void close() {
            said.add("hang up");
        }
    }

    @Test
    @DisplayName("a debugged app has a port here carried to it, by a name no other app on the phone has, and is told its folder's names here and the number of the start at every start")
    void carriesADebugger() {
        app.carryPort(SERVED_ON);
        NotedConnections run = new NotedConnections("/home/ann's/notes", "/mnt/notes");

        app.carryDebugger(run);
        app.open();
        run.newestStart = 7;
        app.startAgain();

        String folders = " --es debug-folders '/home/ann'\\''s/notes\n/mnt/notes'";
        assertThat(adb.asked).contains(TO_PHONE + "forward tcp:0 localabstract:jebol-debug-" + NOTES);
        assertThat(adb.asked).contains(LAUNCH + folders + " --ei debug-start 0 -S");
        assertThat(adb.asked).endsWith(PORT_AGAIN, DEBUGGER_AGAIN, LAUNCH + folders
                + " --ei debug-start 7 --activity-clear-top --activity-single-top --ez restart true");
    }

    @Test
    @DisplayName("the app's debugger is connected to each time the app says that it listens, in place of saying so")
    void connectsToTheDebugger() {
        app.carryPort(SERVED_ON);
        app.carryDebugger(new NotedConnections("/home/ann/notes"));
        app.open();
        adb.logs.add(List.of(
                printed("1766521801.100", "one note"),
                printed("1766521801.200", "an editor can debug this app"),
                printed("1766521802.100", "two notes"),
                printed("1766521802.200", "an editor can debug this app")));

        app.runUntilClosed(said::add);

        assertThat(said).startsWith("one note", "connect 52000", "two notes", "connect 52000");
    }

    @Test
    @DisplayName("what an app that is not debugged prints is left as it is")
    void leavesTheSameWordsOfAnotherAppAlone() {
        open();
        adb.logs.add(List.of(printed("1766521801.200", "an editor can debug this app")));

        app.runUntilClosed(said::add);

        assertThat(said).containsExactly("an editor can debug this app");
    }

    @Test
    @DisplayName("a debugger adb cannot carry is said with the phone it was for")
    void saysTheDebuggerIsNotCarried() {
        app.carryPort(SERVED_ON);
        adb.refused.add("forward");

        assertThatThrownBy(() -> app.carryDebugger(new NotedConnections("/home/ann/notes")))
                .isInstanceOf(ToolRefused.class)
                .hasMessageContaining("the debugger cannot be carried to 1A2B3C4D (Pixel 6)")
                .hasMessageContaining("adb: refused forward");
    }

    @Test
    @DisplayName("the debugger's port is carried and connected to again when the phone is back, and given back at the end")
    void keepsTheDebuggersPort() {
        app.carryPort(SERVED_ON);
        app.carryDebugger(new NotedConnections("/home/ann/notes"));
        app.open();
        adb.asked.clear();
        adb.logs.add(List.of());

        app.runUntilClosed(said::add);

        assertThat(adb.asked).containsSubsequence(PORT_AGAIN, DEBUGGER_AGAIN,
                TO_PHONE + "forward --remove tcp:52000");
        assertThat(adb.count(TO_PHONE + "forward --remove tcp:52000")).isEqualTo(1);
        assertThat(said).containsSubsequence("connect again 52000", "hang up");
    }

    @Test
    @DisplayName("a problem is broadcast to the app as it is written, whatever quotes it has, and opens nothing")
    void showsAProblem() {
        open();

        app.showProblem("main.reb isn't read:\n\"$HOME\"");

        assertThat(adb.asked).containsExactly(TO_PHONE + "shell am broadcast -a dev.jebol.android.DEV_PROBLEM"
                + " -p dev.jebol.example.notes --es problem 'main.reb isn'\\''t read:\n\"$HOME\"'");
    }

    @Test
    @DisplayName("what the app prints is read from the phone's log from when it was opened, and is that app's alone")
    void readsItsLog() {
        open();
        adb.logs.add(List.of(
                "--------- beginning of main",
                printed("1766521801.100", "one note"),
                line("1766521801.150", "10301", "jebol", "another app's"),
                printed("1766521801.200", "  indented: with a colon"),
                printed("1766521801.200", ""),
                line("1766521801.300", "10300", "AndroidRuntime", "FATAL EXCEPTION: main")));

        app.runUntilClosed(said::add);

        assertThat(said).containsExactly("one note", "  indented: with a colon", "", "FATAL EXCEPTION: main");
        assertThat(adb.asked).first().isEqualTo(TO_PHONE
                + "shell logcat -v epoch -v uid -T 1766521800.123 -s jebol:V AndroidRuntime:E");
    }

    @Test
    @DisplayName("the log is read on from its last line, and lines of that same moment are not said twice, nor new ones lost")
    void readsOnFromWhereItWas() {
        open();
        String first = printed("1766521801.200", "first");
        String second = printed("1766521801.200", "second");
        String third = printed("1766521801.200", "third");
        adb.logs.add(List.of(first, second));
        adb.logs.add(List.of(first, second, third));
        adb.logs.add(List.of(first, second, third, printed("1766521809.000", "later")));

        app.runUntilClosed(said::add);

        assertThat(said).containsExactly("first", "second", "third", "later");
        assertThat(adb.asked.stream().filter(asked -> asked.contains("-T 1766521801.200"))).hasSize(2);
    }

    @Test
    @DisplayName("a log that cannot be read is said, and one that ended because the phone has gone is not")
    void saysTheLogCannotBeRead() {
        open();
        adb.logs.add(List.of("logcat: unrecognized option"));
        assertThatThrownBy(() -> app.runUntilClosed(said::add)).isInstanceOf(ToolRefused.class)
                .hasMessageContaining("the log of 1A2B3C4D (Pixel 6) cannot be read")
                .hasMessageContaining("logcat: unrecognized option");

        adb.refused.add("get-state");
        adb.logs.add(List.of("logcat: read failed"));
        app.runUntilClosed(said::add);
        assertThat(said).noneMatch(line -> line.contains("logcat"));
    }

    @Test
    @DisplayName("a phone that comes back is said, has the same port carried here again, and its app is left running if nothing changed")
    void carriesOnWhenThePhoneIsBack() {
        open();
        adb.refused.add("get-state");
        adb.logs.add(List.of());

        app.runUntilClosed(said::add);

        assertThat(said).containsExactly(
                "1A2B3C4D (Pixel 6) has gone. The app runs on there, and this waits for the phone.",
                "1A2B3C4D (Pixel 6) is back.");
        assertThat(adb.asked).containsSubsequence(TO_PHONE + WAIT, PORT_AGAIN);
        assertThat(adb.asked).doesNotContain(RESTART);
    }

    @Test
    @DisplayName("a connection lost for only a moment has its port carried here again all the same, and is not remarked on")
    void carriesOnAfterAMoment() {
        open();
        adb.logs.add(List.of());

        app.runUntilClosed(said::add);

        assertThat(adb.asked).contains(PORT_AGAIN);
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("a file changed while the phone was away starts the app again when it is back, once")
    void startsAgainWhenThePhoneIsBack() {
        open();
        adb.refused.addAll(Set.of("am start", "get-state"));
        app.startAgain();
        app.startAgain();
        adb.refused.clear();
        adb.asked.clear();
        adb.logs.add(List.of());
        adb.logs.add(List.of());

        app.runUntilClosed(said::add);

        assertThat(adb.count(RESTART)).isEqualTo(1);
        assertThat(adb.asked).containsSubsequence(PORT_AGAIN, RESTART);
        assertThat(adb.count(PORT_AGAIN)).isEqualTo(2);
    }

    @Test
    @DisplayName("an app that will not start on a phone that is there is said")
    void saysTheAppWouldNotStart() {
        open();
        adb.refused.add("am start");

        assertThatThrownBy(app::startAgain).isInstanceOf(ToolRefused.class)
                .hasMessageContaining("adb: refused am start");
    }

    @Test
    @DisplayName("the phone's port is given back once, and a phone that has gone by then is nothing to complain of")
    void givesThePortBack() {
        open();
        adb.refused.add("--remove");

        app.close();
        app.close();

        assertThat(adb.asked).containsExactly(TO_PHONE + "reverse --remove tcp:41000");
    }

    @Test
    @DisplayName("it ends when it is told to while it waits for a phone that is away")
    void endsWhileThePhoneIsAway() throws InterruptedException {
        open();
        adb.refused.add("get-state");
        adb.waitsForEver = true;
        adb.logs.add(List.of());
        Thread running = Thread.ofVirtual().start(() -> app.runUntilClosed(said::add));
        adb.isWaiting.await();

        app.close();
        running.join();

        assertThat(said).containsExactly(
                "1A2B3C4D (Pixel 6) has gone. The app runs on there, and this waits for the phone.");
        assertThat(adb.asked).doesNotContain(PORT_AGAIN);
    }
}
