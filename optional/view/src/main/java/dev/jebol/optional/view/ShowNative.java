package dev.jebol.optional.view;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.render.EffectRefusal;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.GobStorage;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PathValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.Collections;
import java.util.IdentityHashMap;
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
            List<GobValue> shown = listGobs(arguments.get(0), evaluator, context);
            EffectRefusal.refuseAnyUnder(arguments.get(0) instanceof NoneValue ? findRoot(evaluator) : shown,
                    evaluator.systemContext().readValueAt("system", "dialects", "draw"));
            shown.forEach(gob -> runThroughScreen(() -> evaluator.ports().screen().show(gob)));
            return arguments.get(0);
        };
    }

    private static List<GobValue> listGobs(Value given, Evaluator evaluator, Context context) {
        return switch (given) {
            case GobValue gob -> List.of(gob);
            case AnyBlockValue block -> removeNested(block.remaining().stream()
                    .map(item -> readWordOrPath(item, evaluator, context))
                    .filter(GobValue.class::isInstance)
                    .map(GobValue.class::cast).collect(Lists.snapshot()));
            default -> List.of();
        };
    }

    private static Value readWordOrPath(Value item, Evaluator evaluator, Context context) {
        return switch (item) {
            case WordValue word -> evaluator.wordValueIn(word, context);
            case PathValue path -> evaluator.pathValueIn(path, context);
            default -> item;
        };
    }

    private static List<GobValue> removeNested(List<GobValue> gobs) {
        Set<GobStorage> held = Collections.newSetFromMap(new IdentityHashMap<>());
        gobs.forEach(gob -> held.add(gob.storage()));
        return gobs.stream().filter(gob -> !isInsideAny(held, gob.storage())).collect(Lists.snapshot());
    }

    private static boolean isInsideAny(Set<GobStorage> held, GobStorage gob) {
        for (GobStorage around = gob.parent(); around != null; around = around.parent()) {
            if (held.contains(around)) {
                return true;
            }
        }
        return false;
    }

    private static List<GobValue> findRoot(Evaluator evaluator) {
        return evaluator.systemContext().readValueAt("system", "view", "screen-gob") instanceof GobValue root
                ? List.of(root)
                : List.of();
    }
}
