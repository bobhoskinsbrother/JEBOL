package org.jebol.adapter.host;

import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC},
        because = "a firing reaches a running app on Linux and macOS through a Unix socket; Windows uses COM")
class AFiringReachesTheRunningAppThroughItsSocketTest {

    @TempDir
    Path runtime;

    @Test
    @DisplayName("a firing handed over reaches the app listening on its socket")
    void reachesTheRunningApp() throws Exception {
        Path socket = runtime.resolve("com.example.notes.socket");
        BlockingQueue<Fired> heard = new LinkedBlockingQueue<>();

        AppActivation listening = AppActivation.listen(socket, heard::add);
        try {
            assertThat(AppActivation.handOver(socket, new Fired(Firing.Kind.JOB, "sync"))).isTrue();

            assertThat(heard.poll(10, TimeUnit.SECONDS)).isEqualTo(new Fired(Firing.Kind.JOB, "sync"));
        } finally {
            listening.close();
        }
    }

    @Test
    @DisplayName("with no app listening, the hand-over says so, so the app is started instead")
    void saysWhenNoAppIsRunning() {
        assertThat(AppActivation.handOver(runtime.resolve("com.example.notes.socket"),
                new Fired(Firing.Kind.ALARM, "wake"))).isFalse();
    }

    @Test
    @DisplayName("a socket left behind by an app that died is taken over by the next one to start")
    void takesOverALeftSocket() throws Exception {
        Path socket = runtime.resolve("com.example.notes.socket");
        Files.createFile(socket);
        BlockingQueue<Fired> heard = new LinkedBlockingQueue<>();

        AppActivation listening = AppActivation.listen(socket, heard::add);
        try {
            assertThat(AppActivation.handOver(socket, new Fired(Firing.Kind.ALARM, "wake"))).isTrue();
            assertThat(heard.poll(10, TimeUnit.SECONDS)).isEqualTo(new Fired(Firing.Kind.ALARM, "wake"));
        } finally {
            listening.close();
        }
    }

    @Test
    @DisplayName("closing the app removes its socket")
    void closingRemovesTheSocket() throws Exception {
        Path socket = runtime.resolve("com.example.notes.socket");

        AppActivation.listen(socket, fired -> { }).close();

        assertThat(socket).doesNotExist();
    }
}
