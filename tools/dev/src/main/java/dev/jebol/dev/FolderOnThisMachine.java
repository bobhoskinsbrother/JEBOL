package dev.jebol.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;

record FolderOnThisMachine(Path folder) {

    Optional<String> findNameIn(String path) {
        try {
            Path above = Path.of(path).getParent();
            while (above != null && !isFolder(above)) {
                above = above.getParent();
            }
            return Optional.ofNullable(above).map(Path::toString);
        } catch (InvalidPathException notAPath) {
            return Optional.empty();
        }
    }

    private boolean isFolder(Path named) {
        try {
            return Files.isSameFile(named, folder);
        } catch (IOException notThere) {
            return false;
        }
    }
}
