package dev.jebol.suite;

import java.nio.file.Paths;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.OutputPort;

public final class SweepRunner {

    private SweepRunner() {
    }

    static void main(String[] argued) throws Exception {
        Interpreter interpreter = SuiteHost.anInterpreterFor(
                SuiteHost.grantEverything(), new OutputPort() {
                    @Override
                    public void write(String text) {
                        System.out.print(text);
                    }

                    @Override
                    public void writeLine(String text) {
                        System.out.println(text);
                    }
                });
        String source = dev.jebol.application.TextFiles.read(Paths.get(argued[0]));
        interpreter.defineNewWordsIn(source);
        interpreter.run("do [\n" + source + "\n]");
    }
}
