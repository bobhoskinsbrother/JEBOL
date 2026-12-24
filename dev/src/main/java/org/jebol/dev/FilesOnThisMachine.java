package org.jebol.dev;

import org.jebol.application.Interpreter;
import org.jebol.debug.SourceFiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Function;

final class FilesOnThisMachine implements SourceFiles {

    private static final String TOP_OF_FILES = "/";

    private final Function<String, Optional<Path>> findServed;

    FilesOnThisMachine(Function<String, Optional<Path>> findServed) {
        this.findServed = findServed;
    }

    @Override
    public Optional<String> findPath(Interpreter running, String address) {
        return address.startsWith(TOP_OF_FILES)
                ? Optional.of(running.hostPath(address))
                : findServed.apply(address).map(Path::toString);
    }

    @Override
    public String identify(String path) {
        try {
            return Path.of(path).toRealPath().toString();
        } catch (IOException | InvalidPathException notThere) {
            return path;
        }
    }

    @Override
    public Optional<String> read(String path) {
        try {
            return Optional.of(new String(Files.readAllBytes(Path.of(path)), StandardCharsets.UTF_8));
        } catch (IOException | InvalidPathException notThere) {
            return Optional.empty();
        }
    }
}
