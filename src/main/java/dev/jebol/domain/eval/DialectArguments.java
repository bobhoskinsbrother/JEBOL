package dev.jebol.domain.eval;

import dev.jebol.domain.value.AnyFunctionValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Catalogue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ContextSlot;
import dev.jebol.domain.value.LitWordValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.ParenValue;
import dev.jebol.domain.value.PathValue;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;

public final class DialectArguments {

    private final Optional<Evaluator> evaluator;

    private final Context where;

    private final List<Value> searchedFirst;

    private DialectArguments(Optional<Evaluator> evaluator, Context where, List<Value> searchedFirst) {
        this.evaluator = evaluator;
        this.where = where;
        this.searchedFirst = searchedFirst;
    }

    public static DialectArguments evaluatedBy(Evaluator evaluator, Context where, List<Value> searchedFirst) {
        return new DialectArguments(Optional.of(evaluator), where, searchedFirst);
    }

    public static DialectArguments withoutEvaluation() {
        return new DialectArguments(Optional.empty(), Context.unbound(), List.of());
    }

    public Optional<Value> evaluate(Value written) {
        return switch (written) {
            case WordValue word -> findInSearchedObjects(word).or(() -> readVariable(word));
            case LitWordValue quoted -> Optional.of(WordValue.of(quoted.spelling()).bindTo(quoted.binding()));
            case ParenValue paren -> evaluator.map(running -> running.evaluateOrRaise(paren, where));
            case PathValue path -> readPath(path);
            default -> Optional.of(written);
        };
    }

    private Optional<Value> readPath(PathValue path) {
        return evaluator.map(running -> running.pathValueIn(path, where))
                .filter(reached -> !(reached instanceof AnyFunctionValue));
    }

    Optional<TypesetValue> findTypesetNamedBy(WordValue word) {
        return readVariable(word)
                .filter(TypesetValue.class::isInstance)
                .map(TypesetValue.class::cast)
                .or(() -> Catalogue.DATATYPES.findTypesetNamed(word.spelling()));
    }

    private Optional<Value> readVariable(AnyWordValue word) {
        Context binding = word.isBound() ? word.binding() : where;
        return Optional.ofNullable(binding.findSlotOrNone(word.canonical())).map(ContextSlot::value);
    }

    private Optional<Value> findInSearchedObjects(WordValue word) {
        for (Value searched : searchedFirst) {
            Value held = switch (searched) {
                case WordValue named -> readVariable(named).orElse(searched);
                case PathValue path -> readPath(path).orElse(searched);
                default -> searched;
            };
            if (held instanceof ObjectValue(Context fields)
                    && fields.hasItsOwnSlotFor(word.canonical())) {
                return Optional.of(fields.ownSlotFor(word.canonical()).value());
            }
        }
        return Optional.empty();
    }
}
