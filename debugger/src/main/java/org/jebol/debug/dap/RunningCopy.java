package org.jebol.debug.dap;

import java.util.List;
import java.util.Optional;

public record RunningCopy(int run, Optional<String> ending, List<String> problems, boolean isOpen) {
}
