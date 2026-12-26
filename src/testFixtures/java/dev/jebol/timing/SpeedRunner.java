package dev.jebol.timing;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.OutputPort;

import java.nio.file.Paths;

public final class SpeedRunner {

    private SpeedRunner() {
    }

    static void main(String[] argued) throws Exception {
        Interpreter interpreter = AnInterpreter.createWithOutput(new OutputPort() {
            @Override
            public void write(String text) {
                System.out.print(text);
            }

            @Override
            public void writeLine(String text) {
                System.out.println(text);
            }
        }, Bounds.standard());
        String source = dev.jebol.application.TextFiles.read(Paths.get(argued[0]));
        interpreter.defineNewWordsIn(source);
        interpreter.run(source);
    }
}
