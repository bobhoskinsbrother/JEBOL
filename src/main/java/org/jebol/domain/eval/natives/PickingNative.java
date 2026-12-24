package org.jebol.domain.eval.natives;

import org.jebol.domain.date.part.DatePart;
import org.jebol.domain.eval.BitsetActions;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.ImagePath;
import org.jebol.domain.eval.VectorPath;
import org.jebol.domain.eval.ports.TcpPort;
import org.jebol.domain.value.BitsetValue;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.ImageValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.MapValue;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.TimeValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.VectorValue;

public abstract class PickingNative extends DefaultNative {

    private static final int WHAT_TRUE_PICKS = 1;

    private static final int WHAT_FALSE_PICKS = 2;

    protected Value pickFrom(Value subject, Value selector, Evaluator evaluator) {
        if (TcpPort.isTcp(subject)) {
            return TcpPort.takeAccepted((PortValue) subject, selector, evaluator.leftOpen());
        }
        return subject instanceof PortValue port && port.findEventQueue().isPresent()
                ? pickByNumberOrLogic(port.findEventQueue().orElseThrow(), selector)
                : pickByNumberOrLogic(subject, selector);
    }

    private Value pickByNumberOrLogic(Value subject, Value selector) {
        return selector instanceof LogicValue(boolean truth) && !takesLogicAsSelector(subject)
                ? subject.pick(truth ? WHAT_TRUE_PICKS : WHAT_FALSE_PICKS)
                : pickBy(subject, selector);
    }

    private static boolean takesLogicAsSelector(Value subject) {
        return subject instanceof BitsetValue
                || subject instanceof DateValue
                || subject instanceof TimeValue
                || subject instanceof VectorValue
                || subject instanceof GobValue
                || subject instanceof ImageValue
                || subject instanceof MapValue;
    }

    protected Value pickBy(Value subject, Value selector) {
        return switch (subject) {
            case BitsetValue members -> new BitsetActions(members).pickForPath(selector);
            case DateValue date -> DatePart.readFrom(date, selector);
            case ImageValue image -> ImagePath.read(image, selector);
            case VectorValue vector -> VectorPath.read(vector, selector);
            case Value anythingElse -> anythingElse.pickBy(selector);
        };
    }
}
