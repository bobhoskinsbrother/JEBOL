package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;

public class IsProtectedNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "protected?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value"));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                LogicValue.of(isProtected(arguments.get(0)));
    }

    private boolean isProtected(Value value) {
        return switch (value) {
            case AnyPathValue path ->
                    path.fieldPathNames().map(ContextSlot::isProtected).orElse(false);
            case AnyBlockValue block -> block.storage().isProtected();
            case AnyStringValue text -> text.storage().isProtected();
            case BinaryValue bytes -> bytes.storage().isProtected();
            case ImageValue picture -> picture.isProtected();
            case VectorValue vector -> vector.storage().isProtected();
            case BitsetValue members -> members.isProtected();
            case MapValue map -> map.isProtected();
            case ObjectValue object -> object.context().isClosedToNewNames();
            case ModuleValue module -> module.context().isClosedToNewNames();
            case AnyWordValue word -> word.isBound()
                    && word.binding().contains(word.canonical())
                    && word.binding().findSlotFor(word.canonical()).isProtected();
            default -> false;
        };
    }
}
