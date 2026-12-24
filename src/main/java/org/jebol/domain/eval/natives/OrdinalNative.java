package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.actions.PickAction;
import org.jebol.domain.eval.ports.ActionSentToPort;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.NativeValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Value;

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
