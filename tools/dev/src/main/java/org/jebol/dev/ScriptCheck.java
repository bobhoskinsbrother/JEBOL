package org.jebol.dev;

import org.jebol.adapter.host.JavaHost;
import org.jebol.application.Interpreter;
import org.jebol.application.ScriptOutcome;
import org.jebol.domain.value.ErrorValue;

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
