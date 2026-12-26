package dev.jebol.debug.dap;

import java.util.List;
import java.util.Optional;

public record RunningCopy(int run, boolean hasBegun, Optional<String> ending, List<String> problems, boolean isOpen) {
}
