package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Actions;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

public class AppendAction extends AddingAction {

    private static final boolean AT_END = true;

    public AppendAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "append";
    }

    @Override
    public boolean refusesProtectedTarget() {
        return true;
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value added = arguments.get(1);
            return switch (arguments.get(0)) {
                case PortValue queue when queue.findEventQueue().isPresent() ->
                        queue.queue(added, AT_END);
                case PortValue file when file.isAFile() -> {
                    if (refinements.contains("dup") || refinements.contains("only")) {
                        throw Raised.of(EvaluationFailure.BAD_REFINES);
                    }
                    yield findFileBehind(file, evaluator).append(added);
                }
                case Value subject when Actions.of(subject).isPresent() ->
                        Actions.of(subject).orElseThrow().append(
                                readWhatIsAskedOf(subject, arguments, refinements, evaluator, context));
                case Value anythingElse -> refuseDatatype(anythingElse);
            };
        };
    }
}
