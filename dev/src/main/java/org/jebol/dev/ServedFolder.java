package org.jebol.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

final class ServedFolder {

    private static final String SEPARATOR = "/";
    private static final String HIDDEN = ".";
    private static final List<String> KEY_ENDINGS =
            List.of(".jks", ".keystore", ".p12", ".pfx", ".p8", ".mobileprovision");

    private final Path folder;

    private ServedFolder(Path folder) {
        this.folder = folder;
    }

    static ServedFolder at(Path folder) throws IOException {
        return new ServedFolder(folder.toRealPath());
    }

    Path folder() {
        return folder;
    }

    Optional<Path> locate(String pathInUrl) {
        String relative = pathInUrl.startsWith(SEPARATOR) ? pathInUrl.substring(1) : pathInUrl;
        if (relative.isEmpty() || !List.of(relative.split(SEPARATOR, -1)).stream().allMatch(ServedFolder::isServedName)) {
            return Optional.empty();
        }
        try {
            return Optional.of(folder.resolve(relative));
        } catch (InvalidPathException unnameable) {
            return Optional.empty();
        }
    }

    Optional<Path> findInFolder(Path hostPath) {
        try {
            Path real = Files.exists(hostPath)
                    ? hostPath.toRealPath()
                    : hostPath.toAbsolutePath().getParent().toRealPath().resolve(hostPath.getFileName());
            return real.startsWith(folder) ? Optional.of(real) : Optional.empty();
        } catch (IOException nowhere) {
            return Optional.empty();
        }
    }

    boolean isServed(Path located) {
        try {
            Path real = located.toRealPath();
            return Files.isRegularFile(real) && real.startsWith(folder) && isServedInFolder(folder.relativize(real));
        } catch (IOException absent) {
            return false;
        }
    }

    String name(Path located) {
        return folder.relativize(located).toString().replace('\\', '/');
    }

    private static boolean isServedInFolder(Path relative) {
        for (Path segment : relative) {
            if (!isServedName(segment.toString())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isServedName(String name) {
        String lowered = name.toLowerCase(Locale.ROOT);
        return !name.isEmpty() && !name.startsWith(HIDDEN) && name.indexOf('\\') < 0
                && KEY_ENDINGS.stream().noneMatch(lowered::endsWith);
    }
}
