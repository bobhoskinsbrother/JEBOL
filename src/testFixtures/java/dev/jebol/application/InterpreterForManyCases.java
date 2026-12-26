package dev.jebol.application;

import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.value.Value;

import java.util.regex.Pattern;

public final class InterpreterForManyCases {

    private static final Pattern CHANGES_MORE_THAN_WORDS = Pattern.compile(
            "protect|system/|secure|random|import|module|export|scheme|codec|trace|echo|recycle|evoke|limit-usage"
                    + "|set-env|change-dir|halt|quit|hidden|(?<![\\w-])(cd|lib|sys|open|stats)(?![\\w-])");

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

    private static final String TEST_CLASS_ENDING = "Test";

    private static String sharingTestClass = "";
    private static InterpreterForManyCases sharedByTestClass;

    private final OutputPort output;
    private Interpreter shared;

    public InterpreterForManyCases() {
        this(OutputPort.discard());
    }

    public InterpreterForManyCases(OutputPort output) {
        this.output = output;
    }

    static synchronized InterpreterForManyCases sharedByCallingTestClass() {
        String calling = callingTestClass();
        if (!calling.equals(sharingTestClass)) {
            sharingTestClass = calling;
            sharedByTestClass = new InterpreterForManyCases();
        }
        return sharedByTestClass;
    }

    private static String callingTestClass() {
        for (StackTraceElement frame : new Throwable().getStackTrace()) {
            String outermost = frame.getClassName().split("\\$", 2)[0];
            if (outermost.endsWith(TEST_CLASS_ENDING)) {
                return outermost;
            }
        }
        throw new IllegalStateException("only a test class shares an interpreter between its cases");
    }

    public String display(String source) {
        Interpreter interpreter = chooseInterpreter(source);
        String shown = interpreter.display(runCase(interpreter, source));
        forgetCase(interpreter);
        return shown;
    }

    public Value evaluate(String source) {
        Interpreter interpreter = chooseInterpreter(source);
        Value value = runCase(interpreter, source).value();
        forgetCase(interpreter);
        return value;
    }

    private Interpreter chooseInterpreter(String source) {
        if (CHANGES_MORE_THAN_WORDS.matcher(source).find()) {
            return AnInterpreter.createWithOutput(output);
        }
        if (shared == null) {
            shared = AnInterpreter.createWithOutput(output);
        }
        return shared;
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
