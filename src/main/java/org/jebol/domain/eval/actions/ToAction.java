package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.ActionValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;

import java.util.List;

public class ToAction extends DefaultNative implements ActionValue {

    @Override
    public String nativeName() {
        return "to";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnyType("type", "value");
    }

    @Override
    public boolean reachesPortActor() {
        return false;
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            if (arguments.get(0) instanceof ErrorValue) {
                throw Raised.of(EvaluationFailure.BAD_MAKE_ARG, ErrorValue.TYPE, arguments.get(1));
            }
            Value converted = arguments.get(0).findDatatypeItStandsFor()
                    .convert(arguments.get(1), evaluator.makeMakerIn(context));
            evaluator.symbols().internWhatWasMade(arguments.get(1), converted);
            return converted;
        };
    }
}
