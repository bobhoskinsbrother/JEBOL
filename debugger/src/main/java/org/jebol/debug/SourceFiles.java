package org.jebol.debug;

import org.jebol.application.Interpreter;

import java.util.Optional;

public interface SourceFiles {

    Optional<String> findPath(Interpreter running, String address);

    String identify(String path);

    Optional<String> read(String path);
}
