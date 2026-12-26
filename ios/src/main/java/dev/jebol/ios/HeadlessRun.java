package dev.jebol.ios;

import dev.jebol.application.Interpreter;

final class HeadlessRun implements AutoCloseable {

    private final RunResources resources;
    private final Interpreter interpreter;

    HeadlessRun(RunResources resources, Interpreter interpreter) {
        this.resources = resources;
        this.interpreter = interpreter;
    }

    Interpreter interpreter() {
        return interpreter;
    }

    @Override
    public void close() {
        try (resources) {
            interpreter.close();
        }
    }
}
