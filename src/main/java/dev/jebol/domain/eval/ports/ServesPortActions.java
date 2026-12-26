package dev.jebol.domain.eval.ports;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ServesPortActions {

    Optional<Value> answers(String action, List<Value> arguments,
            Set<String> refinements, Evaluator evaluator);
}
