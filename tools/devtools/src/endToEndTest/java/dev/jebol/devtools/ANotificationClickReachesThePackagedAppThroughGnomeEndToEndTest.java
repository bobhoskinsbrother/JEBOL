package dev.jebol.devtools;

import dev.jebol.adapter.dbus.DBusConnection;
import dev.jebol.adapter.dbus.DBusVariant;
import dev.jebol.testing.Needs;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_LINUX, requires = Needs.GNOME_DESKTOP,
        because = "GNOME's own notification service, clicked through Mutter")
class ANotificationClickReachesThePackagedAppThroughGnomeEndToEndTest {

    private static final long PATIENCE_SECONDS = 60;
    private static final String TITLE = "Reminder";
    private static final String GTK_NOTIFICATIONS = "org.gtk.Notifications";
    private static final Path DATA_HOME = Path.of(System.getProperty("user.home"), ".local/share");
    private static final Path DESKTOP_ENTRY = DATA_HOME.resolve("applications/" + TheExampleApp.IDENTITY + ".desktop");
    private static final Path DBUS_SERVICE = DATA_HOME.resolve("dbus-1/services/" + TheExampleApp.IDENTITY + ".service");
    private static final String MAIN = """
            REBOL []
            either exists? %show.txt [
                body: read/string %show.txt
                delete %show.txt
                write notification:// [title: "Reminder" body: body tag: "clicked"]
                write %shown.txt "shown"
                if exists? %wait.txt [
                    n: open notification://
                    n/awake: func [event] [heard: event true]
                    heard: none
                    wait [n 60]
                    write %heard.txt mold reduce [to word! heard/type heard/data]
                ]
            ][
                heard: none
                n: open notification://
                n/awake: func [event] [heard: event true]
                wait [n 60]
                write %heard.txt mold reduce [to word! heard/type heard/data]
            ]
            quit
            """;

    @TempDir
    static Path scratch;

    private static Path launcher;
    private static String sessionBus;

    @BeforeAll
    static void installTheAppForThisUser() throws Exception {
        sessionBus = DBusConnection.sessionBusAddress(System.getenv()).orElseThrow();
        Path root = scratch.resolve("root");
        launcher = root.resolve("opt/" + TheExampleApp.IDENTITY + "/bin/notes");
        Path startsTheLauncher = scratch.resolve("notes");
        Files.writeString(startsTheLauncher, """
                #!/bin/sh
                exec %s "$@"
                """.formatted(launcher));
        assertThat(startsTheLauncher.toFile().setExecutable(true)).isTrue();
        Files.createDirectories(DESKTOP_ENTRY.getParent());
        Files.createDirectories(DBUS_SERVICE.getParent());
        Files.writeString(DESKTOP_ENTRY, """
                [Desktop Entry]
                Type=Application
                Name=%s
                Exec=%s
                DBusActivatable=true
                """.formatted(TheExampleApp.TITLE, startsTheLauncher));
        Files.writeString(DBUS_SERVICE, PackageDeb.dbusServiceFor(TheExampleApp.IDENTITY, startsTheLauncher.toString()));
        try (DBusConnection bus = DBusConnection.open(sessionBus)) {
            bus.call(DBusConnection.BUS_NAME, "/org/freedesktop/DBus", DBusConnection.BUS_NAME, "ReloadConfig", "",
                    List.of());
        }

        TheExampleApp example = TheExampleApp.copiedInto(scratch);
        Files.writeString(example.directory().resolve("main.reb"), MAIN);
        example.run("packageDeb");
        Path deb;
        try (Stream<Path> made = Files.list(example.directory().resolve("build/jebol/linux/package"))) {
            deb = made.filter(path -> path.toString().endsWith(".deb")).findFirst().orElseThrow();
        }
        assertThat(new ProcessBuilder("dpkg-deb", "-x", deb.toString(), root.toString()).start().waitFor()).isZero();
        requireGnomeKnowsTheApp();
    }

    private static void requireGnomeKnowsTheApp() {
        try (DBusConnection bus = DBusConnection.open(sessionBus)) {
            bus.call(GTK_NOTIFICATIONS, "/org/gtk/Notifications", GTK_NOTIFICATIONS, "AddNotification", "ssa{sv}",
                    List.of(TheExampleApp.IDENTITY, "known", Map.of(
                            "title", DBusVariant.ofString("known"),
                            "priority", DBusVariant.ofString("low"))));
            bus.call(GTK_NOTIFICATIONS, "/org/gtk/Notifications", GTK_NOTIFICATIONS, "RemoveNotification", "ss",
                    List.of(TheExampleApp.IDENTITY, "known"));
        }
    }

    @AfterAll
    static void uninstallTheApp() throws IOException {
        Files.deleteIfExists(DESKTOP_ENTRY);
        Files.deleteIfExists(DBUS_SERVICE);
        try (DBusConnection bus = DBusConnection.open(sessionBus)) {
            bus.call(DBusConnection.BUS_NAME, "/org/freedesktop/DBus", DBusConnection.BUS_NAME, "ReloadConfig", "",
                    List.of());
        }
    }

    @BeforeEach
    void forgetTheLastRun() throws IOException {
        Files.createDirectories(theAppsStore());
        for (String marker : List.of("show.txt", "wait.txt", "shown.txt", "heard.txt")) {
            Files.deleteIfExists(theAppsStore().resolve(marker));
        }
    }

    private static Path theAppsStore() {
        return DATA_HOME.resolve(TheExampleApp.IDENTITY);
    }

    private static void waitFor(String marker) throws IOException, InterruptedException {
        Path store = theAppsStore();
        Path written = store.resolve(marker);
        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            store.register(watching, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(written) || Files.size(written) == 0) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as("the app wrote no " + marker + " within " + PATIENCE_SECONDS + " seconds")
                        .isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
    }

    private static Process start() throws IOException {
        return new ProcessBuilder(launcher.toString()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    }

    @Test
    @DisplayName("a click on the banner of an app that has stopped starts it, and its script hears the click with the tag")
    void aClickStartsTheStoppedApp() throws Exception {
        String body = "Stopped " + UUID.randomUUID();
        try (DesktopBanners banners = GnomeShellBanners.on(sessionBus)) {
            DesktopBanners.Watching banner = banners.watchFor(body);
            Files.writeString(theAppsStore().resolve("show.txt"), body);
            Process showing = start();
            assertThat(showing.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)).isTrue();
            assertThat(theAppsStore().resolve("shown.txt")).exists();

            assertThat(banner.pressAndRead()).contains(TITLE, body);
        }

        waitFor("heard.txt");
        assertThat(Files.readString(theAppsStore().resolve("heard.txt"), StandardCharsets.UTF_8))
                .isEqualTo("""
                        [active "clicked"]""");
    }

    @Test
    @DisplayName("a click on the banner of an app still running reaches its open port")
    void aClickReachesTheRunningApp() throws Exception {
        String body = "Running " + UUID.randomUUID();
        Process running;
        try (DesktopBanners banners = GnomeShellBanners.on(sessionBus)) {
            DesktopBanners.Watching banner = banners.watchFor(body);
            Files.writeString(theAppsStore().resolve("show.txt"), body);
            Files.writeString(theAppsStore().resolve("wait.txt"), "");
            running = start();
            waitFor("shown.txt");

            assertThat(banner.pressAndRead()).contains(TITLE, body);
        }

        assertThat(running.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)).isTrue();
        assertThat(Files.readString(theAppsStore().resolve("heard.txt"), StandardCharsets.UTF_8))
                .isEqualTo("""
                        [active "clicked"]""");
    }
}
