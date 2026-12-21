package org.jebol.suite;

import org.jebol.application.Bounds;
import org.jebol.application.Conclusion;
import org.jebol.application.Interpreter;
import org.jebol.application.ScriptOutcome;
import org.jebol.application.TextFiles;
import org.jebol.domain.host.OutputPort;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;

public final class MutantRunner {

    private static final Duration LONGEST_A_CASE_MAY_RUN = Duration.ofSeconds(5);
    private static final long MEMORY_A_CASE_MAY_HOLD = 512L * 1024 * 1024;
    private static final String MARKER = "#MUT# ";

    private MutantRunner() {
    }

    static void main(String[] argued) throws Exception {
        Interpreter interpreter = SuiteHost.anInterpreterFor(caseBounds(), printingOutput());
        interpreter.run(TextFiles.read(Paths.get(argued[0])));
        List<String> mutants = Files.readAllLines(Paths.get(argued[1]));
        int start = Integer.parseInt(argued[2]);
        for (int number = start; number <= mutants.size(); number++) {
            runCase(interpreter, number, encodedSource(mutants.get(number - 1)));
        }
        System.out.println();
        System.out.println(MARKER + "done");
        System.out.flush();
    }

    private static void runCase(Interpreter interpreter, int number, String encoded) {
        ScriptOutcome outcome = interpreter.run("mutation-case " + number + " {" + encoded + "}");
        if (outcome.conclusion() == Conclusion.TIMED_OUT) {
            report(number, "timeout");
        } else if (outcome.conclusion() != Conclusion.PRODUCED_VALUE) {
            report(number, "harness " + outcome.conclusion());
        }
        System.out.flush();
    }

    private static void report(int number, String outcome) {
        System.out.println();
        System.out.println(MARKER + number + " " + outcome);
    }

    private static String encodedSource(String line) {
        return line.substring(line.lastIndexOf('\t') + 1);
    }

    private static Bounds caseBounds() {
        return SuiteHost.grantEverything()
                .withTimeLimit(LONGEST_A_CASE_MAY_RUN)
                .withMemoryCeiling(MEMORY_A_CASE_MAY_HOLD);
    }

    private static OutputPort printingOutput() {
        return new OutputPort() {
            @Override
            public void write(String text) {
                System.out.print(text);
            }

            @Override
            public void writeLine(String text) {
                System.out.println(text);
            }
        };
    }
}
