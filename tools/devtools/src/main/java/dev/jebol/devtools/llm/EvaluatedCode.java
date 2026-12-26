package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.time.Duration;
import java.util.concurrent.TimeoutException;

record EvaluatedCode(DebuggerLine line, Debuggee debuggee) {

    String run(String source, int call, Duration longest) throws TimeoutException {
        String printedBefore = debuggee.takePrinted();
        Message asked = Message.empty()
                .with("expression", source).with("frameId", call).with("context", "repl");
        try {
            String value = describeValue(line.ask("evaluate", asked, longest));
            return debuggee.takePrinted() + value;
        } catch (ToolFailed failed) {
            throw new ToolFailed(debuggee.takePrinted() + failed.getMessage());
        } finally {
            debuggee.putBack(printedBefore);
        }
    }

    static String describeValue(Message value) {
        String type = value.text("type").orElse("");
        return type.equals("unset!") ? "It gives no value." : "== " + value.text("result").orElse("") + "\n" + type;
    }
}
