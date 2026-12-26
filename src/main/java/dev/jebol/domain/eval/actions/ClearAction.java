package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Actions;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.StructValue;
import dev.jebol.domain.value.Value;

public class ClearAction extends SeriesOrFileAction {

    public ClearAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "clear";
    }

    @Override
    public boolean refusesProtectedTarget() {
        return true;
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case NoneValue nothing -> nothing;
            case PortValue file when file.isAFile() ->
                    findFileBehind(file, evaluator).truncateAtPosition();
            case PortValue queue when queue.findEventQueue().isPresent() ->
                    queue.withItsQueueEmptied();
            case Value subject when Actions.of(subject).isPresent() ->
                    Actions.of(subject).orElseThrow().clear();
            case StructValue struct -> {
                struct.clear();
                yield struct;
            }
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }
}
