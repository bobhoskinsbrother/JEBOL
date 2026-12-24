package org.jebol.debug.dap;

import java.util.List;
import java.util.Optional;

public record Launch(String program, Optional<String> folder, List<String> arguments, List<String> switches) {
}
