package dev.jebol.dev;

import dev.jebol.application.Interpreter;
import dev.jebol.debug.SourceFiles;

import java.util.Optional;
import java.util.Queue;

record NotedFiles(SourceFiles files, Queue<String> read) implements SourceFiles {

    @Override
    public Optional<String> findPath(Interpreter running, String address) {
        return files.findPath(running, address);
    }

    @Override
    public String identify(String path) {
        return files.identify(path);
    }

    @Override
    public Optional<String> read(String path) {
        read.add(path);
        return files.read(path);
    }
}
