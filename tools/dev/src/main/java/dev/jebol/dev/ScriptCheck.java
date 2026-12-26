package dev.jebol.dev;

import dev.jebol.adapter.host.JavaHost;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.domain.value.ErrorValue;

import java.util.HexFormat;
import java.util.Optional;

final class ScriptCheck {

    private final Interpreter reader = new JavaHost().create();

    Optional<String> findProblem(byte[] script) {
        ScriptOutcome read = reader.run("load #{" + HexFormat.of().formatHex(script) + "} true");
        return read.value() instanceof ErrorValue
                ? Optional.of(reader.responseBasedOnOutcome(read).strip())
                : Optional.empty();
    }
}
