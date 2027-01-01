package dev.jebol.dev;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class WhatTheAppUsesHereIsWatchedTest {

    private static final String SAVED_LAST = "last.txt";

    @TempDir
    Path directory;

    private final BlockingQueue<List<String>> changed = new LinkedBlockingQueue<>();
    private Path app;
    private ServedFolder served;
    private WatchedFiles watched;

    @BeforeEach
    void watch() throws IOException {
        app = Files.createDirectories(directory.resolve("app"));
        save("words.txt", "one");
        save(SAVED_LAST, "one");
        served = ServedFolder.at(app);
        watched = new WatchedFiles(served);
        watched.reportTo(changed::add);
        watched.wasRead(app.resolve(SAVED_LAST), bytes("one"));
    }

    @AfterEach
    void stop() throws IOException {
        watched.close();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private void save(String name, String contents) throws IOException {
        Path beside = Files.writeString(directory.resolve("being-saved"), contents);
        Files.move(beside, app.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private void assertNothingElseReported() throws Exception {
        save(SAVED_LAST, "two");
        assertThat(changed.take()).containsExactly(SAVED_LAST);
        assertThat(changed).isEmpty();
    }

    @Test
    @DisplayName("a file the app read here is reported when it changes")
    void watchesWhatWasReadHere() throws Exception {
        watched.wasRead(app.resolve("words.txt"), bytes("one"));

        save("words.txt", "two");

        assertThat(changed.take()).containsExactly("words.txt");
    }

    @Test
    @DisplayName("a file that changed after the app read it and before that was told is reported by the next change")
    void comparesWithWhatWasRead() throws Exception {
        watched.wasRead(app.resolve("words.txt"), bytes("before"));

        save(SAVED_LAST, "two");

        assertThat(changed.take()).containsExactlyInAnyOrder(SAVED_LAST, "words.txt");
    }

    @Test
    @DisplayName("a file the app writes is its own, whether it read it before or asks for it after")
    void leavesOutWhatTheAppWrites() throws Exception {
        watched.wasRead(app.resolve("words.txt"), bytes("one"));
        watched.willChange(app.resolve("words.txt"));
        save("words.txt", "written by the app");
        watched.wasRead(app.resolve("words.txt"), bytes("written by the app"));
        watched.read(served.locate("words.txt").orElseThrow());
        save("words.txt", "written again");

        assertNothingElseReported();
    }

    @Test
    @DisplayName("what a test loads from an app's folder of tests is not reported when it changes")
    void leavesOutTheTests() throws Exception {
        save("app.reb", "title: {Notes}");
        Files.createDirectories(app.resolve("tests"));
        save("tests/help.reb", "one");
        watched.wasRead(app.resolve("tests/help.reb"), bytes("one"));

        save("tests/help.reb", "two");

        assertNothingElseReported();
    }

    @Test
    @DisplayName("a folder named tests is as any other where there is no app")
    void watchesTestsOutsideAnApp() throws Exception {
        Files.createDirectories(app.resolve("tests"));
        save("tests/help.reb", "one");
        watched.wasRead(app.resolve("tests/help.reb"), bytes("one"));

        save("tests/help.reb", "two");

        assertThat(changed.take()).containsExactly("tests/help.reb");
    }

    @Test
    @DisplayName("a run begins with nothing asked for and nothing written")
    void beginsAfresh() throws Exception {
        watched.willChange(app.resolve("words.txt"));
        watched.beginRun();
        save(SAVED_LAST, "two");

        watched.wasRead(app.resolve("words.txt"), bytes("one"));
        save("words.txt", "two");

        assertThat(changed.take()).containsExactly("words.txt");
    }

    @Test
    @DisplayName("a file outside the app's folder, and one the app leaves out of what it serves, are not watched")
    void leavesOutWhatIsNotTheApps() throws Exception {
        Path outside = Files.writeString(directory.resolve("outside.txt"), "one");
        Path hidden = Files.writeString(app.resolve(".env"), "one");
        watched.wasRead(outside, bytes("one"));
        watched.wasRead(hidden, bytes("one"));

        Files.writeString(outside, "two");
        Files.writeString(hidden, "two");

        assertNothingElseReported();
    }
}
