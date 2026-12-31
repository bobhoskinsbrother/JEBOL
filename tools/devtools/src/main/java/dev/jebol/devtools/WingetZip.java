package dev.jebol.devtools;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

final class WingetZip {

    private static final Path JARS_FOLDER = Path.of("app");

    private WingetZip() {
    }

    static void write(Path image, Path target) throws IOException {
        try (Stream<Path> walked = Files.walk(image); ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(target))) {
            for (Path each : walked.filter(Files::isRegularFile).sorted().toList()) {
                Path name = image.relativize(each);
                zip.putNextEntry(new ZipEntry(name.toString().replace('\\', '/')));
                if (isRuntimeJar(name)) {
                    copyJarWithEmptyFolders(each, zip);
                } else {
                    Files.copy(each, zip);
                }
                zip.closeEntry();
            }
        }
    }

    private static boolean isRuntimeJar(Path name) {
        return JARS_FOLDER.equals(name.getParent()) && name.toString().endsWith(".jar");
    }

    private static void copyJarWithEmptyFolders(Path jar, OutputStream target) throws IOException {
        try (ZipInputStream from = new ZipInputStream(Files.newInputStream(jar))) {
            ZipOutputStream to = new ZipOutputStream(target);
            for (ZipEntry each = from.getNextEntry(); each != null; each = from.getNextEntry()) {
                ZipEntry copied = new ZipEntry(each.getName());
                copied.setTime(each.getTime());
                if (each.isDirectory()) {
                    copied.setMethod(ZipEntry.STORED);
                    copied.setSize(0);
                    copied.setCrc(0);
                }
                to.putNextEntry(copied);
                from.transferTo(to);
                to.closeEntry();
            }
            to.finish();
        }
    }
}
