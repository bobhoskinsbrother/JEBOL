package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.Firing;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Set;

public abstract class FiringNative extends BackgroundNative {

    private final Firing.Kind kind;
    private final HostService service;

    protected FiringNative(GrantedServices granted, Firing.Kind kind, HostService service) {
        super(granted);
        this.kind = kind;
        this.service = service;
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("name", Set.of(WordValue.TYPE)),
                Parameter.of("timing", Set.of(BlockValue.TYPE)),
                Parameter.of("script", Set.of(FileValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> askBackground(evaluator, service, background -> {
            String name = ((AnyWordValue) arguments.get(0)).spelling();
            Firing firing = new Firing(kind, name,
                    TimingDialect.read(kind, (AnyBlockValue) arguments.get(1)),
                    readScriptName((FileValue) arguments.get(2)));
            return describe(background.schedule(firing));
        });
    }

    private static String readScriptName(FileValue script) {
        if (script.text().chars().anyMatch(Character::isISOControl)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, script);
        }
        return script.text();
    }
}
