package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.host.HostService;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class ZoomWindowNative extends ScreenNative {

    public ZoomWindowNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "zoom-window";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("window", Set.of(GobValue.TYPE)),
                Parameter.of("factor", Set.of(DecimalValue.TYPE, IntegerValue.TYPE)),
                Parameter.of("centre", Set.of(PairValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            GobValue window = (GobValue) arguments.get(0);
            double factor = readFactor(arguments.get(1));
            PairValue centre = (PairValue) arguments.get(2);
            runThroughScreen(() -> evaluator.ports().screen().zoomWindow(window, factor, centre));
            return UnsetValue.unset();
        };
    }

    private static double readFactor(Value given) {
        return switch (given) {
            case IntegerValue(long whole) -> whole;
            case DecimalValue decimal -> decimal.quantity();
            default -> 1.0;
        };
    }
}
