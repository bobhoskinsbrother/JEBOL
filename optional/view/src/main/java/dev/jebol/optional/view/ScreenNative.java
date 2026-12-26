package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.natives.WindowNative;
import dev.jebol.domain.host.ScreenPort;

import java.util.function.Supplier;

public abstract class ScreenNative extends WindowNative {

    protected ScreenNative(GrantedServices granted) {
        super(granted);
    }

    protected void runThroughScreen(Runnable operation) {
        askThroughScreen(() -> {
            operation.run();
            return null;
        });
    }

    protected <T> T askThroughScreen(Supplier<T> asking) {
        try {
            return asking.get();
        } catch (ScreenPort.Denied denied) {
            throw refuseForHost(denied.errorId(), denied.getMessage());
        }
    }
}
