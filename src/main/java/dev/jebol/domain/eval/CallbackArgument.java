package dev.jebol.domain.eval;

import dev.jebol.domain.value.DeclaresParameters;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.OperatorValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.ParameterKind;
import dev.jebol.domain.value.RefinementValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;

final class CallbackArgument {

    private CallbackArgument() {
    }

    static Optional<Value> findParameterRefusing(Value given, int position, Value callback) {
        List<Parameter> written = listParameters(callback);
        return position < written.size() && !takes(written.get(position), given)
                ? Optional.of(writeParameter(written.get(position)))
                : Optional.empty();
    }

    private static List<Parameter> listParameters(Value callback) {
        return switch (callback) {
            case OperatorValue operator -> listParameters(operator.underlying());
            case DeclaresParameters function -> function.parameters().stream()
                    .filter(parameter -> parameter.kind() != ParameterKind.RETURN_TYPE)
                    .collect(Lists.snapshot());
            default -> List.of();
        };
    }

    private static boolean takes(Parameter parameter, Value given) {
        return parameter.kind() == ParameterKind.REFINEMENT
                ? given instanceof LogicValue || given instanceof NoneValue
                : parameter.accepts(given.datatype());
    }

    private static Value writeParameter(Parameter parameter) {
        return parameter.kind() == ParameterKind.REFINEMENT
                ? RefinementValue.of(parameter.name())
                : parameter.asWrittenInSpec();
    }
}
