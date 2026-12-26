package dev.jebol.domain.eval.ports;

import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.Value;

import java.util.function.Supplier;

public final class FileSystemCalls {

    public Value answerOrRaise(Supplier<Value> operation) {
        try {
            return operation.get();
        } catch (FilePort.Denied denied) {
            throw denied.raise();
        }
    }

    Value answerOrRaiseNaming(AnyStringValue file, Supplier<Value> operation) {
        try {
            return operation.get();
        } catch (FilePort.Denied denied) {
            throw namesFileItself(denied, file.text()) ? denied.raiseNaming(file) : denied.raise();
        }
    }

    private static boolean namesFileItself(FilePort.Denied denied, String path) {
        return denied.subject().equals(path) && !path.endsWith("/");
    }
}
