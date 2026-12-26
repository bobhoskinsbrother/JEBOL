package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.Postbox;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.EventValue;
import dev.jebol.domain.value.JavaObjectValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class DoCallbackNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "do-callback";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("event", Set.of(EventValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            EventValue event = (EventValue) arguments.get(0);
            if (event.model() == EventValue.Model.CALLBACK
                    && event.attached() instanceof JavaObjectValue carried
                    && carried.held().orElse(null) instanceof Postbox.Callback callback) {
                return answer(callback, evaluator);
            }
            return NoneValue.none();
        };
    }

    private Value answer(Postbox.Callback callback, Evaluator evaluator) {
        try {
            Value answer = evaluator.applyFunction(
                    callback.target().context().readValueAt(callback.word()), callback.arguments());
            callback.answer().answer(answer);
            return answer;
        } catch (RuntimeException failed) {
            callback.answer().fail(failed);
            throw failed;
        }
    }
}
