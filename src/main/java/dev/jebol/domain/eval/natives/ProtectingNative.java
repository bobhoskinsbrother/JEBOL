package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public abstract class ProtectingNative extends DefaultNative {

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWhateverComesAlong("target");
    }

    protected void changeProtection(Value target, Protection wanted, Set<String> refinements,
            Evaluator evaluator, Context context) {

        new ProtectionChange(wanted, refinements, name -> readVariable(name, evaluator, context)).applyTo(target);
    }

    private Value readVariable(Value name, Evaluator evaluator, Context context) {
        return switch (name) {
            case WordValue word -> word.findBoundSlot().value();
            case PathValue path -> readUnlessFunction(path, evaluator.pathValueIn(path, context));
            default -> name;
        };
    }

    private Value readUnlessFunction(PathValue path, Value held) {
        return held instanceof DefinedFunctionValue || held instanceof NativeValue ? path : held;
    }
}
