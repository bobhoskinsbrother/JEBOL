package org.jebol.ios;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.application.LayeredFiles;
import org.jebol.domain.host.DeclaredApp;
import org.jebol.domain.host.FilePort;

import java.nio.file.Path;
import java.util.Optional;

record CarriedFolder(Path folder, DeclaredApp declared) {

    private static final int PARTS = 3;

    static Optional<CarriedFolder> given() {
        return NativeBridge.carried().map(CarriedFolder::parse);
    }

    static CarriedFolder parse(String described) {
        String[] parts = described.split("\n", PARTS);
        if (parts.length != PARTS) {
            throw new IllegalStateException("the carried app is described as folder, colour and look: " + described);
        }
        return new CarriedFolder(Path.of(parts[0]),
                DeclaredApp.fromWritten(blankAsNone(parts[1]), blankAsNone(parts[2])));
    }

    private static String blankAsNone(String part) {
        return part.isEmpty() ? null : part;
    }

    FilePort under(FilePort store) {
        return new LayeredFiles(store, FileSystemPort.rootFileSystem(folder));
    }
}
