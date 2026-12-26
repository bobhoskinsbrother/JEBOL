package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.actions.PickAction;
import dev.jebol.domain.eval.ports.ActionSentToPort;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.NativeValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public abstract class OrdinalNative extends PickingNative {

    private static final NativeValue PICK = new PickAction();

    protected abstract int position();

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWhateverComesAlong("series");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value subject = arguments.get(0);
            Value position = IntegerValue.of(position());
            return subject instanceof PortValue port
                    ? pickFromPort(port, position, evaluator)
                    : pickFrom(subject, position, evaluator);
        };
    }

    private Value pickFromPort(PortValue port, Value position, Evaluator evaluator) {
        List<Value> sent = port.actorWrittenInRebol().isPresent() ? List.of(port) : List.of(port, position);
        return ActionSentToPort.answer(PICK, sent, Set.of(), evaluator)
                .orElseGet(() -> pickFrom(port, position, evaluator));
    }
}
