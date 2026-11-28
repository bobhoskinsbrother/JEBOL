package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.List;

public class ScheduledNative extends BackgroundNative {

    public ScheduledNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "scheduled";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> askBackground(evaluator,
                grantedSchedulingService(), background -> {
                    List<Value> listed = new ArrayList<>();
                    background.listScheduled().forEach(each -> listed.add(describe(each)));
                    return BlockValue.of(listed);
                });
    }
}
