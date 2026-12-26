package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.LocalFileConvention;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class ToRebolFileNative extends DefaultNative {

    private final LocalFileConvention convention;

    public ToRebolFileNative(LocalFileConvention convention) {
        this.convention = convention;
    }

    @Override
    public String nativeName() {
        return "to-rebol-file";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("path", Set.of(FileValue.TYPE, StringValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value path = arguments.get(0);
            return FileValue.of(convention.readLocalPath(((AnyStringValue) path).text())
                    .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, path)));
        };
    }
}
