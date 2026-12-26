package dev.jebol.debug.dap;

import dev.jebol.application.Interpreter;
import dev.jebol.debug.SourceFiles;

import java.util.Optional;

final class OneFile implements SourceFiles {

    static final String PATH = "/main.reb";

    private volatile String source;

    OneFile(String source) {
        this.source = source;
    }

    void change(String changed) {
        source = changed;
    }

    @Override
    public Optional<String> findPath(Interpreter running, String address) {
        return Optional.of(address);
    }

    @Override
    public String identify(String path) {
        return path;
    }

    @Override
    public Optional<String> read(String path) {
        return Optional.of(source).filter(found -> path.equals(PATH));
    }
}
