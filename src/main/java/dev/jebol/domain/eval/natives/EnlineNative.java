package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.LocalFileConvention;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;

public class EnlineNative extends DefaultNative {

    private final LocalFileConvention convention;

    public EnlineNative(LocalFileConvention convention) {
        this.convention = convention;
    }

    @Override
    public String nativeName() {
        return "enline";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series", TypesetValue.ANY_STRING.membersAnd(BlockValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case AnyStringValue text -> convention == LocalFileConvention.WINDOWS
                    ? text.withCarriageReturnBeforeEachLineFeed()
                    : text.withOneLineFeedPerEnding();
            case Value lines -> throw Raised.of(EvaluationFailure.NOT_DONE);
        };
    }
}
