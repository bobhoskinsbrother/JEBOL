package dev.jebol.adapter.host;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;

final class NamedPipe implements AutoCloseable {

    private static final int READ_SIZE = 32 * 1024;
    private static final byte NEVER_IN_TEXT = (byte) 0xFF;

    private final OutputStream shown;
    private final File place;
    private final RandomAccessFile bothEnds;
    private final byte[] mark = makeMark();
    private final Object marking = new Object();
    private final Queue<CountDownLatch> awaited = new ConcurrentLinkedQueue<>();
    private volatile boolean closing;

    private NamedPipe(OutputStream shown, File place) throws IOException {
        this.shown = shown;
        this.place = place;
        this.bothEnds = new RandomAccessFile(place, "rw");
    }

    static Optional<NamedPipe> open(OutputStream shown) {
        if (File.separatorChar == '\\') {
            return Optional.empty();
        }
        try {
            Path folder = Files.createTempDirectory("jebol-programs");
            folder.toFile().deleteOnExit();
            Path place = folder.resolve("printed");
            if (!make(place)) {
                Files.delete(folder);
                return Optional.empty();
            }
            place.toFile().deleteOnExit();
            NamedPipe pipe = new NamedPipe(shown, place.toFile());
            DaemonThreads.start("jebol-showing-programs", pipe::showUntilClosed);
            return Optional.of(pipe);
        } catch (IOException notMade) {
            return Optional.empty();
        }
    }

    private static boolean make(Path place) throws IOException {
        try {
            return new ProcessBuilder("mkfifo", "-m", "600", place.toString()).start().waitFor() == 0;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static byte[] makeMark() {
        byte[] mark = (" " + UUID.randomUUID()).getBytes(StandardCharsets.US_ASCII);
        mark[0] = NEVER_IN_TEXT;
        return mark;
    }

    ProcessBuilder.Redirect redirect() {
        return ProcessBuilder.Redirect.appendTo(place);
    }

    void awaitShown() throws InterruptedException {
        CountDownLatch reached = new CountDownLatch(1);
        try {
            writeMark(reached);
        } catch (IOException closed) {
            return;
        }
        reached.await();
    }

    private void writeMark(CountDownLatch reached) throws IOException {
        synchronized (marking) {
            awaited.add(reached);
            bothEnds.write(mark);
        }
    }

    private void showUntilClosed() {
        byte[] arrived = new byte[READ_SIZE];
        int held = 0;
        try (bothEnds) {
            while (!closing || !awaited.isEmpty()) {
                int length = held + bothEnds.read(arrived, held, arrived.length - held);
                int from = showUpToLastMark(arrived, length);
                int to = findStartOfCutMark(arrived, from, length);
                show(arrived, from, to);
                held = length - to;
                System.arraycopy(arrived, to, arrived, 0, held);
            }
        } catch (IOException gone) {
            closing = true;
        } finally {
            awaited.forEach(CountDownLatch::countDown);
        }
    }

    private int showUpToLastMark(byte[] arrived, int length) {
        int from = 0;
        for (int at = findMark(arrived, from, length); at < length; at = findMark(arrived, from, length)) {
            show(arrived, from, at);
            awaited.remove().countDown();
            from = at + mark.length;
        }
        return from;
    }

    private int findMark(byte[] arrived, int from, int length) {
        for (int at = from; at + mark.length <= length; at++) {
            if (isMarkAt(arrived, at, mark.length)) {
                return at;
            }
        }
        return length;
    }

    private int findStartOfCutMark(byte[] arrived, int from, int length) {
        for (int at = Math.max(from, length - mark.length + 1); at < length; at++) {
            if (isMarkAt(arrived, at, length - at)) {
                return at;
            }
        }
        return length;
    }

    private boolean isMarkAt(byte[] arrived, int at, int length) {
        return arrived[at] == NEVER_IN_TEXT && Arrays.equals(arrived, at, at + length, mark, 0, length);
    }

    private void show(byte[] arrived, int from, int to) {
        if (from == to) {
            return;
        }
        try {
            shown.write(arrived, from, to - from);
            shown.flush();
        } catch (IOException ignored) {
        }
    }

    @Override
    public void close() {
        closing = true;
        try {
            writeMark(new CountDownLatch(1));
        } catch (IOException ignored) {
        }
        place.delete();
        place.getParentFile().delete();
    }
}
