package dev.jebol.ios;

import java.util.Optional;

public final class NativeInterruptions {

    private NativeInterruptions() {
    }

    public static Optional<String> reasonToStop(Optional<String> boundedReason) {
        collectIfRequested();
        return NativeBridge.shouldStop()
                ? Optional.of("the host asked the script to stop")
                : boundedReason;
    }

    static void collectIfRequested() {
        if (NativeBridge.takeMemoryWarning()) {
            System.gc();
            NativeBridge.eventProcessed(NativeBridge.MEMORY_WARNING);
        }
    }
}
