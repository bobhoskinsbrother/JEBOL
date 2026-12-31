package dev.jebol.devtools;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class DebArchive {

    private static final String ARCHIVE_START = "!<arch>\n";
    private static final String MEMBER_HEADER = "%-16s%-12d%-6d%-6d%-8s%-10d`\n";
    private static final String FILE_MODE = "100644";
    private static final String FORMAT_VERSION = "2.0\n";

    private DebArchive() {
    }

    static void write(Path target, String control, Path root, List<Path> runnable, long changedAtSeconds)
            throws IOException {
        ByteArrayOutputStream controls = new ByteArrayOutputStream();
        try (TarArchive tar = TarArchive.gzippedTo(controls, changedAtSeconds)) {
            tar.addFolder(".");
            tar.addFile("./control", control.getBytes(StandardCharsets.UTF_8), false);
        }
        ByteArrayOutputStream files = new ByteArrayOutputStream();
        try (TarArchive tar = TarArchive.gzippedTo(files, changedAtSeconds)) {
            tar.addTree(root, ".", runnable);
        }
        try (OutputStream out = Files.newOutputStream(target)) {
            out.write(ARCHIVE_START.getBytes(StandardCharsets.US_ASCII));
            addMember(out, "debian-binary", FORMAT_VERSION.getBytes(StandardCharsets.US_ASCII), changedAtSeconds);
            addMember(out, "control.tar.gz", controls.toByteArray(), changedAtSeconds);
            addMember(out, "data.tar.gz", files.toByteArray(), changedAtSeconds);
        }
    }

    private static void addMember(OutputStream out, String name, byte[] contents, long changedAtSeconds)
            throws IOException {
        out.write(MEMBER_HEADER.formatted(name, changedAtSeconds, 0, 0, FILE_MODE, contents.length)
                .getBytes(StandardCharsets.US_ASCII));
        out.write(contents);
        if (contents.length % 2 == 1) {
            out.write('\n');
        }
    }
}
