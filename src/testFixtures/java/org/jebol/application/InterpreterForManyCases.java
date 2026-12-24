package org.jebol.application;

import org.jebol.domain.host.OutputPort;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

public final class InterpreterForManyCases implements AfterAllCallback {

    private static final String FORGET_WORDS = """
            do bind [
                foreach word words-of system/contexts/user [
                    either all [in system/contexts/lib word value? in system/contexts/lib word] [
                        set/any in system/contexts/user word get/any in system/contexts/lib word
                    ] [
                        unset in system/contexts/user word
                    ]
                ]
            ] system/contexts/lib
            """;

    private final OutputPort output;
    private Interpreter shared;

    public InterpreterForManyCases() {
        this(OutputPort.discard());
    }

    public InterpreterForManyCases(OutputPort output) {
        this.output = output;
    }

    public String display(String source) {
        Interpreter interpreter = chooseInterpreter(source);
        String shown = interpreter.display(runCase(interpreter, source));
        forgetCase(interpreter);
        return shown;
    }

    public String moldAll(String source) {
        Interpreter interpreter = chooseInterpreter(source);
        String molded = Molder.moldAll(runCase(interpreter, source).value());
        forgetCase(interpreter);
        return molded;
    }

    @Override
    public void afterAll(ExtensionContext testClass) {
        shared = null;
    }

    private Interpreter chooseInterpreter(String source) {
        if (locksWhatLaterCasesUse(source)) {
            return AnInterpreter.createWithOutput(output);
        }
        if (shared == null) {
            shared = AnInterpreter.createWithOutput(output);
        }
        return shared;
    }

    private static boolean locksWhatLaterCasesUse(String source) {
        return source.contains("protect");
    }

    private static ScriptOutcome runCase(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.run(source);
    }

    private void forgetCase(Interpreter interpreter) {
        if (interpreter == shared) {
            interpreter.run(FORGET_WORDS);
        }
    }
}
