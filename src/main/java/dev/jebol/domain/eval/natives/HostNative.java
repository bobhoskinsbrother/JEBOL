package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.ports.FileSystemCalls;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Value;

import java.util.function.Supplier;

public abstract class HostNative extends DefaultNative {

    protected final GrantedServices granted;
    private final FileSystemCalls fileSystem = new FileSystemCalls();

    protected HostNative(GrantedServices granted) {
        this.granted = granted;
    }

    protected Value runThroughFileSystem(Supplier<Value> operation) {
        return fileSystem.answerOrRaise(operation);
    }
}
