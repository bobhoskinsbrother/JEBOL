package dev.jebol.optional.view;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.render.EffectRefusal;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class ShowNative extends ScreenNative {

    public ShowNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "show";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("gob", Set.of(GobValue.TYPE, NoneValue.TYPE, BlockValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            EffectRefusal.refuseAnyUnder(listGobsToBeShown(arguments.get(0), evaluator),
                    evaluator.systemContext().readValueAt("system", "dialects", "draw"));
            if (arguments.get(0) instanceof GobValue gob) {
                runThroughScreen(() -> evaluator.ports().screen().show(gob));
            }
            return arguments.get(0);
        };
    }

    private static List<GobValue> listGobsToBeShown(Value given, Evaluator evaluator) {
        return switch (given) {
            case GobValue gob -> List.of(gob);
            case AnyBlockValue gobs -> gobs.remaining().stream()
                    .filter(GobValue.class::isInstance)
                    .map(GobValue.class::cast).collect(Lists.snapshot());
            default -> evaluator.systemContext().readValueAt("system", "view", "screen-gob")
                    instanceof GobValue root
                    ? List.of(root)
                    : List.of();
        };
    }
}
