package dev.jebol.dev;

import java.util.List;
import java.util.function.Consumer;

interface DeviceTool extends AutoCloseable {

    String run(List<String> arguments);

    void follow(List<String> arguments, Consumer<String> line);

    @Override
    void close();
}
