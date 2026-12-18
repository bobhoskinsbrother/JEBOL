package org.jebol.ios;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class FolderTree {

    private FolderTree() {
    }

    public static Path createWithParents(Path folder) throws IOException {
        Path absolute = folder.toAbsolutePath();
        if (Files.isDirectory(absolute)) {
            return folder;
        }
        if (Files.exists(absolute)) {
            throw new FileAlreadyExistsException(absolute.toString());
        }
        Path parent = absolute.getParent();
        if (parent != null) {
            createWithParents(parent);
        }
        Files.createDirectory(absolute);
        return folder;
    }
}
