package dev.jebol.domain.eval.watch;

import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.Value;

public sealed interface Evaluation {

    record Gave(Value value) implements Evaluation {
    }

    record Refused(ErrorValue error) implements Evaluation {
    }

    record Halted() implements Evaluation {
    }
}
