package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.nio.file.Path;
import java.util.Optional;

record AskedBreakpoint(Path file, int line, Optional<String> condition, Optional<String> message) {

    Message describe() {
        return Message.empty().with("line", line).with("condition", condition).with("logMessage", message);
    }
}
