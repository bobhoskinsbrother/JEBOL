package dev.jebol.domain.eval;

import dev.jebol.domain.host.OutputPort;

record EchoedOutput(OutputPort output, OutputPort echo) implements OutputPort {

    @Override
    public void write(String text) {
        output.write(text);
        echo.write(text);
    }

    @Override
    public void writeError(String text) {
        output.writeError(text);
        echo.write(text);
    }

    @Override
    public void flush() {
        output.flush();
        echo.flush();
    }
}
