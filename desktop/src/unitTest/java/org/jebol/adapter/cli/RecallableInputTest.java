package org.jebol.adapter.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(30)
class RecallableInputTest {

    private final PipedOutputStream keyboard = new PipedOutputStream();
    private final CountDownLatch reading = new CountDownLatch(1);
    private RecallableInput input;

    @BeforeEach
    void plugIn() throws IOException {
        PipedInputStream typed = new PipedInputStream(keyboard);
        input = new RecallableInput(new InputStream() {

            @Override
            public int read() throws IOException {
                return typed.read();
            }

            @Override
            public int read(byte[] into, int offset, int length) throws IOException {
                reading.countDown();
                return typed.read(into, offset, length);
            }

            @Override
            public int available() throws IOException {
                return typed.available();
            }
        });
    }

    @AfterEach
    void unplug() throws IOException {
        keyboard.close();
    }

    private void type(String text) throws IOException {
        keyboard.write(text.getBytes(StandardCharsets.UTF_8));
        keyboard.flush();
    }

    private CompletableFuture<String> readInBackground() {
        return CompletableFuture.supplyAsync(this::readOnce, work -> Thread.ofVirtual().start(work));
    }

    private String readOnce() {
        byte[] into = new byte[100];
        int length = input.read(into, 0, into.length);
        return length < 0 ? "(ended)" : new String(into, 0, length, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("what is typed is read")
    void readsWhatIsTyped() throws Exception {
        type("hello");

        assertThat(readOnce()).isEqualTo("hello");
    }

    @Test
    @DisplayName("a read that waits ends when it is recalled, and what is typed next goes to the reader after it")
    void endsAWaitingReadWhenRecalled() throws Exception {
        CompletableFuture<String> waiting = readInBackground();
        reading.await();

        input.recall();
        assertThat(waiting.get()).isEqualTo("(ended)");
        assertThat(readOnce()).isEqualTo("(ended)");

        input.resume();
        type("for the next");
        assertThat(readOnce()).isEqualTo("for the next");
    }

    @Test
    @DisplayName("a byte is read at a time, and the rest is kept")
    void readsAByteAtATime() throws Exception {
        type("ab");

        assertThat(input.read()).isEqualTo('a');
        assertThat(input.read()).isEqualTo('b');
    }

    @Test
    @DisplayName("what has been typed is counted before it is read, whoever asked for it")
    void countsWhatHasArrived() throws Exception {
        assertThat(input.available()).isZero();
        type("abc");
        assertThat(input.available()).isEqualTo(3);
        assertThat(input.read()).isEqualTo('a');

        assertThat(input.available()).isEqualTo(2);
    }

    @Test
    @DisplayName("the end of what is typed is the end for every reader")
    void ends() {
        RecallableInput finished = new RecallableInput(new ByteArrayInputStream(new byte[] {'x'}));
        input = finished;

        assertThat(readOnce()).isEqualTo("x");
        assertThat(readOnce()).isEqualTo("(ended)");
        finished.recall();
        finished.resume();
        assertThat(readOnce()).isEqualTo("(ended)");
    }
}
