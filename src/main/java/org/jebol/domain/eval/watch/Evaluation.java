package org.jebol.domain.eval.watch;

import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.Value;

public sealed interface Evaluation {

    record Gave(Value value) implements Evaluation {
    }

    record Refused(ErrorValue error) implements Evaluation {
    }

    record Halted() implements Evaluation {
    }
}
