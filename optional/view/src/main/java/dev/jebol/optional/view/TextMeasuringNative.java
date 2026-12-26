package dev.jebol.optional.view;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.render.GobText;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.PairValue;

public abstract class TextMeasuringNative extends ScreenNative {

    protected TextMeasuringNative(GrantedServices granted) {
        super(granted);
    }

    protected GobText gobText(GobValue gob, Evaluator evaluator) {
        granted.require(HostService.WINDOWS);
        return askThroughScreen(() -> new GobText(gob, evaluator.ports().screen().textMeasurement()));
    }

    protected PairValue roundToWholePixels(double across, double down) {
        return PairValue.of(Math.round(across), Math.round(down));
    }
}
