package org.jebol.dev;

import org.jebol.debug.dap.Message;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

final class NoteOfOpenApp {

    private final Path file;
    private final String contents;

    private NoteOfOpenApp(Path file, String contents) {
        this.file = file;
        this.contents = contents;
    }

    static NoteOfOpenApp about(Path file, int debugPort, String place, String address) {
        return new NoteOfOpenApp(file, Message.empty().with("port", debugPort)
                .with("process", (int) ProcessHandle.current().pid())
                .with("place", place).with("address", address).write());
    }

    void leave() {
        Path beside = file.resolveSibling(file.getFileName() + "." + ProcessHandle.current().pid());
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(beside, contents);
            Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(this::takeAway));
    }

    private void takeAway() {
        try {
            if (Files.isRegularFile(file) && Files.readString(file).equals(contents)) {
                Files.delete(file);
            }
        } catch (IOException kept) {
            System.err.println(file + " is still there: " + kept.getMessage());
        }
    }
}
