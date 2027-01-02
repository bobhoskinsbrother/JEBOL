package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static dev.jebol.testing.OnEachTarget.expected;
import static dev.jebol.testing.OnEachTarget.on;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;
import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Timeout(value = 240, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@RunsOn(value = {DESKTOP_WINDOWS, DESKTOP_MAC}, because = "Linux's window is asked of its X server, which a test of its own does")
class TheInstalledAppShowsItsWindowEndToEndTest {

    private static final String IDENTITY = "dev.jebol.devtools";

    @TempDir
    Path scratch;

    private UnpackedDevtoolsApp unpacked;
    private Process app;

    @AfterEach
    void closeTheApp() throws Exception {
        List<ProcessHandle> started = findStarted();
        if (app != null) {
            app.descendants().forEach(ProcessHandle::destroy);
            app.destroy();
            app.waitFor();
        }
        if (Files.isRegularFile(ownFolder().resolve("service/connection.reb"))) {
            Process stopped = withTestHome(new ProcessBuilder(unpacked.java().toString(), "-jar",
                    unpacked.tools().toString(), "stop-service", "--rebol").redirectErrorStream(true)).start();
            String said = new String(stopped.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(stopped.waitFor()).as(said).isZero();
        }
        waitForEndOf(started);
    }

    private List<ProcessHandle> findStarted() {
        String folder = scratch.getFileName().toString();
        return ProcessHandle.allProcesses()
                .filter(each -> each.info().command().filter(command -> command.contains(folder)).isPresent()).toList();
    }

    private void waitForEndOf(List<ProcessHandle> started) throws Exception {
        for (ProcessHandle each : started) {
            each.onExit().get(30, TimeUnit.SECONDS);
            new ProcessBuilder(expected(
                    on(DESKTOP_WINDOWS, new String[]{"powershell", "-NoProfile", "-Command",
                            "Wait-Process -Timeout 30 -ErrorAction SilentlyContinue -Id " + each.pid()}),
                    on(DESKTOP_MAC, new String[]{"true"}))).start().waitFor();
        }
    }

    private Path ownFolder() {
        return scratch.resolve(expected(on(DESKTOP_MAC, "home/Library/Application Support"), on(DESKTOP_WINDOWS, "data")))
                .resolve(IDENTITY);
    }

    private ProcessBuilder withTestHome(ProcessBuilder starting) throws IOException {
        starting.environment().put("HOME", Files.createDirectories(scratch.resolve("home")).toString());
        starting.environment().put("APPDATA", Files.createDirectories(scratch.resolve("data")).toString());
        return starting;
    }

    private Path rememberAnApp() throws IOException {
        Path remembered = Files.createDirectories(scratch.resolve("remembered")).toRealPath();
        Files.writeString(remembered.resolve("app.reb"), "title: {Remembered}");
        Files.writeString(remembered.resolve("main.reb"), "print 1");
        Path store = Files.createDirectories(ownFolder());
        Files.writeString(store.resolve("newer-versions.reb"), "wanted? #(false)");
        String asRebolWritesIt = expected(
                on(DESKTOP_MAC, remembered.toString()),
                on(DESKTOP_WINDOWS, "/" + remembered.toString().replace(":", "").replace('\\', '/')));
        return Files.writeString(store.resolve("devtools-settings.reb"), "folders [%" + asRebolWritesIt + "/]");
    }

    private static boolean savedSettings(WatchService writes, Path settings) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
        for (long remaining; (remaining = deadline - System.nanoTime()) > 0; ) {
            WatchKey key = writes.poll(remaining, TimeUnit.NANOSECONDS);
            if (key == null) {
                return false;
            }
            boolean saved = key.pollEvents().stream().anyMatch(event -> settings.getFileName().equals(event.context()));
            key.reset();
            if (saved) {
                return true;
            }
        }
        return false;
    }

    private String describe(Path settings, Path said) {
        try {
            return "It has %s, its settings are %s, its service said %s and the launcher said %s".formatted(describeWindows(),
                    Files.readString(settings), Files.readString(ownFolder().resolve("service.log")), Files.readString(said));
        } catch (IOException | InterruptedException untold) {
            return "What it did could not be read: " + untold;
        }
    }

    private String describeWindows() throws IOException, InterruptedException {
        String processes = Stream.concat(Stream.of(app.toHandle()), app.descendants())
                .map(each -> Long.toString(each.pid())).collect(Collectors.joining(","));
        return UnpackedDevtoolsApp.run(scratch, expected(
                on(DESKTOP_WINDOWS, new String[]{"powershell", "-NoProfile", "-Command", """
                        Get-Process -Id %s -ErrorAction SilentlyContinue |
                            Where-Object { $_.MainWindowHandle -ne [IntPtr]::Zero } |
                            ForEach-Object { 'a window of ' + $_.ProcessName }
                        exit 0
                        """.formatted(processes)}),
                on(DESKTOP_MAC, new String[]{"osascript", "-l", "JavaScript", "-e", """
                        ObjC.import('CoreGraphics');
                        const onScreen = $.CGWindowListCopyWindowInfo($.kCGWindowListOptionOnScreenOnly, 0);
                        ObjC.deepUnwrap(ObjC.castRefToObject(onScreen))
                            .filter(each => [%s].includes(each.kCGWindowOwnerPID) && each.kCGWindowLayer === 0)
                            .map(each => 'a window of ' + each.kCGWindowOwnerName).join('\\n')
                        """.formatted(processes)})));
    }

    @Test
    @DisplayName("started, it opens its window with the app that was open last, and keeps its settings in its user's folder")
    void showsItsWindow() throws Exception {
        unpacked = UnpackedDevtoolsApp.in(scratch);
        Path settings = rememberAnApp();
        Path said = scratch.resolve("said.txt");
        Path launcher = scratch.resolve(expected(
                on(DESKTOP_MAC, "JEBOL Devtools.app/Contents/MacOS/JEBOL Devtools"),
                on(DESKTOP_WINDOWS, "JEBOL Devtools/JEBOL Devtools.exe")));
        try (WatchService writes = settings.getFileSystem().newWatchService()) {
            settings.getParent().register(writes, StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_CREATE);

            app = withTestHome(new ProcessBuilder(launcher.toString()).redirectErrorStream(true)
                    .redirectOutput(said.toFile())).start();

            assertThat(savedSettings(writes, settings))
                    .as(() -> "the workbench opened the app it remembered. " + describe(settings, said))
                    .isTrue();
        }
        assertThat(describeWindows().lines()).containsExactly("a window of JEBOL Devtools");
        assertThat(app.isAlive()).isTrue();
        assertThat(said).content().doesNotContain("rror");
    }
}
