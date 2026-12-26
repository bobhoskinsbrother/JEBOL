package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Binder;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;

public class InNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "in";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("object", TypesetValue.ANY_OBJECT.membersAnd(BlockValue.TYPE)),
                Parameter.of("word",
                        TypesetValue.ANY_WORD.membersAnd(BlockValue.TYPE, ParenValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            if (arguments.get(0) instanceof AnyBlockValue searched
                    && !(searched instanceof PathValue)) {
                return findFirstHolderIn(searched, arguments.get(1), evaluator, context);
            }
            Context frame = contextFrom(arguments.get(0));
            if (arguments.get(1) instanceof AnyBlockValue body) {
                return Binder.bindFromHead(body, frame, Binder.ALL_WAY_DOWN);
            }
            AnyWordValue word = (AnyWordValue) arguments.get(1);
            return frame.holds(word.canonical()) ? word.bindTo(frame) : NoneValue.none();
        };
    }

    private Context contextFrom(Value value) {
        return switch (value) {
            case ObjectValue object -> object.context();
            case PortValue port -> port.context();
            case ModuleValue module -> module.context();
            case ErrorValue raised -> raised.fieldsAsContext().orElseThrow();
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, value);
        };
    }

    private Value findFirstHolderIn(
            AnyBlockValue searched, Value wanted, Evaluator evaluator, Context context) {

        if (!(wanted instanceof AnyWordValue word)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, wanted);
        }
        for (Value item : searched.remaining()) {
            Value resolved = switch (item) {
                case AnyWordValue named when named.isBound() && named.looksUpItsDeclaration()
                        && named.binding().contains(named.canonical()) ->
                        named.binding().findSlotFor(named.canonical()).value();
                case PathValue path -> evaluator.evaluateOrRaise(BlockValue.of(List.of(path)), context);
                default -> item;
            };
            if (resolved instanceof ObjectValue(Context holder)
                    && holder.holds(word.canonical())) {
                return word.bindTo(holder);
            }
        }
        return NoneValue.none();
    }
}
