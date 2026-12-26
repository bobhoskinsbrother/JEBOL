package dev.jebol.ios;

import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;
import java.nio.file.attribute.FileTime;
import java.time.Instant;

public final class FileStat {

    private static final int MODIFIED = 0;
    private static final int ACCESSED = 2;
    private static final int CREATED = 4;
    private static final int SIZE = 6;
    private static final int FIELDS = 7;

    private FileStat() {
    }

    public static FileTime modified(String path) {
        return timeAt(path, MODIFIED);
    }

    public static FileTime accessed(String path) {
        return timeAt(path, ACCESSED);
    }

    public static FileTime created(String path) {
        return timeAt(path, CREATED);
    }

    public static long size(String path) {
        return read(path)[SIZE];
    }

    private static FileTime timeAt(String path, int which) {
        long[] found = read(path);
        return FileTime.from(Instant.ofEpochSecond(found[which], found[which + 1]));
    }

    private static long[] read(String path) {
        long[] found = new long[FIELDS];
        byte[] name = (path + "\0").getBytes(StandardCharsets.UTF_8);
        jebol_file_stat(Address.ofData(name), Address.ofData(found));
        return found;
    }

    @Import(name = "jebol_file_stat")
    @Include("jebol_native.h")
    private static native int jebol_file_stat(Address path, Address fields);
}
