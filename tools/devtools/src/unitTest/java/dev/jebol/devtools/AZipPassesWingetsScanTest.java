package dev.jebol.devtools;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class AZipPassesWingetsScanTest {

    @TempDir
    Path directory;

    private Path image;
    private Path zip;

    @BeforeEach
    void layOutAnImage() throws IOException {
        image = directory.resolve("notes");
        Files.createDirectories(image.resolve("app/jebol-app"));
        Files.writeString(image.resolve("notes.exe"), "a program");
        writeJar(image.resolve("app/jebol.jar"));
        writeJar(image.resolve("app/jebol-app/theirs.jar"));
        zip = directory.resolve("notes.zip");
    }

    private static void writeJar(Path jar) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new ZipEntry("META-INF/"));
            out.closeEntry();
            out.putNextEntry(new ZipEntry("META-INF/one.txt"));
            out.write("one one one one".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
    }

    private Path unzip(String name) throws IOException {
        Path unzipped = directory.resolve("unzipped");
        try (ZipFile opened = new ZipFile(zip.toFile())) {
            Files.copy(opened.getInputStream(opened.getEntry(name)), unzipped);
        }
        return unzipped;
    }

    @Test
    @DisplayName("a folder in a jar of JEBOL's holds no bytes, as WinGet takes one that does for malware, and its files are the same")
    void aFolderHoldsNothing() throws IOException {
        try (ZipFile built = new ZipFile(image.resolve("app/jebol.jar").toFile())) {
            assertThat(built.getEntry("META-INF/").getCompressedSize()).isPositive();
        }

        WingetZip.write(image, zip);

        try (ZipFile jar = new ZipFile(unzip("app/jebol.jar").toFile())) {
            assertThat(jar.stream().map(ZipEntry::getName)).containsExactly("META-INF/", "META-INF/one.txt");
            assertThat(jar.getEntry("META-INF/").getCompressedSize()).isZero();
            assertThat(jar.getInputStream(jar.getEntry("META-INF/one.txt"))).hasContent("one one one one");
        }
    }

    @Test
    @DisplayName("every file is there, with the program at the top, and a jar of the app's own is not changed")
    void theAppsOwnAreAsTheyWere() throws IOException {
        WingetZip.write(image, zip);

        try (ZipFile opened = new ZipFile(zip.toFile())) {
            assertThat(opened.stream().map(ZipEntry::getName).toList())
                    .containsExactlyInAnyOrderElementsOf(List.of("notes.exe", "app/jebol.jar", "app/jebol-app/theirs.jar"));
        }
        assertThat(unzip("app/jebol-app/theirs.jar")).hasSameBinaryContentAs(image.resolve("app/jebol-app/theirs.jar"));
    }
}
