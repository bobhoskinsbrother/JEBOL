package dev.jebol.debug.dap;

import java.util.List;
import java.util.Optional;

public record RunningCopy(int run, boolean hasBegun, Optional<String> ending, List<String> problems, boolean isOpen,
                          Optional<String> opensAt) {

    public RunningCopy(int run, boolean hasBegun, Optional<String> ending, List<String> problems, boolean isOpen) {
        this(run, hasBegun, ending, problems, isOpen, Optional.empty());
    }

    public RunningCopy awaitingBrowserAt(String address) {
        return new RunningCopy(run, hasBegun, ending, problems, false, Optional.of(address));
    }
}
