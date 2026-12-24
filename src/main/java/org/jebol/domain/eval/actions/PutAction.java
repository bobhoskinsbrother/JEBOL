package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.Comparison;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class PutAction extends DefaultNative implements ActionValue {

    private static final int NOT_FOUND = -1;

    @Override
    public String nativeName() {
        return "put";
    }

    @Override
    public boolean refusesProtectedTarget() {
        return true;
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("target"),
                Parameter.of("key", TypesetValue.ANY_TYPE.members()),
                Parameter.of("value", TypesetValue.ANY_TYPE.members()),
                Parameter.belongTo("skip", "size", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("case", "skip");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> put(arguments, refinements);
    }

    private Value put(List<Value> arguments, Set<String> refinements) {
        Value key = arguments.get(1);
        Value written = arguments.get(2);
        switch (arguments.get(0)) {
            case MapValue map -> map.put(key, written, refinements.contains("case"));
            case ObjectValue object when key instanceof AnyWordValue field ->
                    putIntoObject(object, field, written);
            case ObjectValue ignored -> throw Raised.of(EvaluationFailure.INVALID_ARG, key);
            case AnyBlockValue block -> putIntoBlock(block, key, written,
                    recordWidth(arguments, refinements), refinements.contains("case"));
            case Value anythingElse -> refuseDatatype(anythingElse);
        }
        return written;
    }

    private void putIntoObject(ObjectValue object, AnyWordValue field, Value written) {
        if (object.context().isClosedToNewNames()) {
            throw Raised.of(EvaluationFailure.PROTECTED);
        }
        object.context().refuseFieldSpeltLikeItsOwnSelf(field);
        ContextSlot slot = object.context().register(field.spelling());
        if (slot.isHidden() || slot.isProtected()) {
            throw Raised.of(EvaluationFailure.HIDDEN);
        }
        slot.setValue(written);
    }

    private void putIntoBlock(
            AnyBlockValue block, Value key, Value written, int stride, boolean mindingCase) {
        List<Value> items = block.remaining();
        int found = findKeyPosition(items, key, stride, mindingCase);
        if (found == NOT_FOUND) {
            block.storage().append(key);
            block.storage().append(written);
        } else if (found + 1 >= items.size()) {
            block.storage().append(written);
        } else {
            block.storage().set(block.index() + found + 1, written);
        }
    }

    private int findKeyPosition(
            List<Value> items, Value key, int stride, boolean mindingCase) {
        for (int at = 0; at < items.size(); at += stride) {
            boolean matches = mindingCase
                    ? Comparison.areIdenticallyEqual(items.get(at), key)
                    : Comparison.areLooselyEqual(items.get(at), key);
            if (matches) {
                return at;
            }
        }
        return NOT_FOUND;
    }

    private int recordWidth(List<Value> arguments, Set<String> refinements) {
        return refinementArgument("skip", 0, arguments, refinements)
                .map(size -> Int32.readAtLeast(1, size))
                .orElse(1);
    }
}
