package dev.jebol.adapter.host;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BootLaunchers {

    private static final String BEGINNING = "jebol-boot-";
    private static final Pattern NAME = Pattern.compile(BEGINNING + "(\\d{1,18})-\\d+\\.(sh|cmd|classpath)");
    private static final Duration KEPT_AT_LEAST = Duration.ofDays(1);

    private final Path folder;

    BootLaunchers(Path folder) {
        this.folder = folder;
    }

    Path create(String ending) throws IOException {
        removeLeftovers();
        Path launcher = Files.createTempFile(folder, BEGINNING + ProcessHandle.current().pid() + "-", ending);
        launcher.toFile().deleteOnExit();
        return launcher;
    }

    private void removeLeftovers() {
        try (DirectoryStream<Path> launchers = Files.newDirectoryStream(folder, BEGINNING + "*")) {
            for (Path launcher : launchers) {
                if (isLeftover(launcher)) {
                    launcher.toFile().delete();
                }
            }
        } catch (IOException | DirectoryIteratorException leftForTheNextToStart) {
            return;
        }
    }

    private static boolean isLeftover(Path launcher) throws IOException {
        Matcher named = NAME.matcher(launcher.getFileName().toString());
        return named.matches()
                && ProcessHandle.of(Long.parseLong(named.group(1))).isEmpty()
                && Files.getLastModifiedTime(launcher).toInstant().isBefore(Instant.now().minus(KEPT_AT_LEAST));
    }
}
