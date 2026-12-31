package dev.jebol.devtools;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

final class TarArchive implements Closeable {

    private static final int BLOCK = 512;
    private static final int LONGEST_NAME = 100;
    private static final int CHECKSUM_AT = 148;
    private static final int CHECKSUM_LENGTH = 8;
    private static final int FILE_MODE = 0644;
    private static final int RUNNABLE_MODE = 0755;
    private static final char FILE = '0';
    private static final char FOLDER = '5';
    private static final char LONG_NAME = 'L';
    private static final String LONG_NAME_ENTRY = "././@LongLink";

    private final OutputStream out;
    private final long changedAt;

    private TarArchive(OutputStream out, long changedAt) {
        this.out = out;
        this.changedAt = changedAt;
    }

    static TarArchive gzippedTo(OutputStream target, long changedAtSeconds) throws IOException {
        return new TarArchive(new GZIPOutputStream(target), changedAtSeconds);
    }

    void addTree(Path folder, String name, List<Path> runnable) {
        try (Stream<Path> walked = Files.walk(folder)) {
            for (Path each : walked.sorted().toList()) {
                String below = folder.relativize(each).toString().replace('\\', '/');
                String entry = below.isEmpty() ? name : name + "/" + below;
                if (Files.isDirectory(each)) {
                    addFolder(entry);
                } else {
                    addFile(entry, Files.readAllBytes(each), runnable.contains(each));
                }
            }
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    void addFolder(String name) throws IOException {
        addEntry(name + "/", RUNNABLE_MODE, FOLDER, new byte[0]);
    }

    void addFile(String name, byte[] contents, boolean isRunnable) throws IOException {
        addEntry(name, isRunnable ? RUNNABLE_MODE : FILE_MODE, FILE, contents);
    }

    private void addEntry(String name, int mode, char type, byte[] contents) throws IOException {
        byte[] spelled = name.getBytes(StandardCharsets.UTF_8);
        if (spelled.length > LONGEST_NAME) {
            byte[] ended = new byte[spelled.length + 1];
            System.arraycopy(spelled, 0, ended, 0, spelled.length);
            writeEntry(LONG_NAME_ENTRY.getBytes(StandardCharsets.US_ASCII), FILE_MODE, LONG_NAME, ended);
        }
        writeEntry(spelled, mode, type, contents);
    }

    private void writeEntry(byte[] name, int mode, char type, byte[] contents) throws IOException {
        byte[] header = new byte[BLOCK];
        System.arraycopy(name, 0, header, 0, Math.min(name.length, LONGEST_NAME));
        putOctal(header, 100, 8, mode);
        putOctal(header, 108, 8, 0);
        putOctal(header, 116, 8, 0);
        putOctal(header, 124, 12, contents.length);
        putOctal(header, 136, 12, changedAt);
        header[156] = (byte) type;
        putText(header, 257, "ustar  ");
        putText(header, 265, "root");
        putText(header, 297, "root");
        putText(header, CHECKSUM_AT, " ".repeat(CHECKSUM_LENGTH));
        int sum = 0;
        for (byte each : header) {
            sum += each & 0xFF;
        }
        putOctal(header, CHECKSUM_AT, CHECKSUM_LENGTH - 1, sum);
        out.write(header);
        out.write(contents);
        out.write(new byte[(BLOCK - contents.length % BLOCK) % BLOCK]);
    }

    private static void putOctal(byte[] header, int at, int length, long number) {
        String digits = Long.toOctalString(number);
        putText(header, at, "0".repeat(length - 1 - digits.length()) + digits);
        header[at + length - 1] = 0;
    }

    private static void putText(byte[] header, int at, String text) {
        byte[] spelled = text.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(spelled, 0, header, at, spelled.length);
    }

    @Override
    public void close() throws IOException {
        out.write(new byte[2 * BLOCK]);
        out.close();
    }
}
