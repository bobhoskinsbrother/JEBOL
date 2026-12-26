package dev.jebol.adapter.host;

import dev.jebol.application.DriveLetterFiles;
import dev.jebol.domain.host.FilePort;

import java.io.File;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

public final class MachineFiles {

    private static final char WINDOWS_SEPARATOR = '\\';

    private MachineFiles() {
    }

    public static FilePort openEveryFile() {
        return File.separatorChar == WINDOWS_SEPARATOR
                ? mountEveryDrive()
                : FileSystemPort.rootFileSystem(Path.of("/"));
    }

    public static DriveLetterFiles mountEveryDrive() {
        Map<String, FilePort> drives = new TreeMap<>();
        for (Path driveRoot : FileSystems.getDefault().getRootDirectories()) {
            drives.put(driveRoot.toString().substring(0, 1), FileSystemPort.rootFileSystem(driveRoot));
        }
        return new DriveLetterFiles(drives, "/");
    }
}
