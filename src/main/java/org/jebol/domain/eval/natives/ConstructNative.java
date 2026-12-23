package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.read.HeaderFieldScanner;
import org.jebol.domain.value.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class ConstructNative extends DefaultNative {

    private static final int WHERE_PROTOTYPE_ARRIVES = 1;

    @Override
    public String nativeName() {
        return "construct";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("body",
                        Set.of(BlockValue.TYPE, StringValue.TYPE, BinaryValue.TYPE)),
                Parameter.belongTo("with", "object", Set.of(ObjectValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("only", "with");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Context built = Context.makeChildOf(evaluator.systemContext());
            ObjectValue constructed = new ObjectValue(built);
            built.pointItsOwnSelfAt(constructed);
            List<Value> items = listItemsFrom(arguments.get(0));
            refuseAnyFieldSpeltLikeItsOwnSelf(built, items);
            if (refinements.contains("with")
                    && arguments.size() > WHERE_PROTOTYPE_ARRIVES
                    && arguments.get(WHERE_PROTOTYPE_ARRIVES)
                            instanceof ObjectValue(Context prototype)) {
                prototype.listFieldsExceptSelf().forEach(built::register);
            }
            constructInto(built, items, refinements.contains("only"));
            return constructed;
        };
    }

    private void refuseAnyFieldSpeltLikeItsOwnSelf(Context built, List<Value> items) {
        items.stream()
                .filter(SetWordValue.class::isInstance)
                .forEach(built::refuseFieldSpeltLikeItsOwnSelf);
    }

    private List<Value> listItemsFrom(Value body) {
        return switch (body) {
            case AnyBlockValue block -> block.remaining();
            case AnyStringValue text -> HeaderFieldScanner.scan(text.text());
            case BinaryValue bytes -> HeaderFieldScanner.scan(
                    new String(bytes.octetsFromHere(), StandardCharsets.UTF_8));
            default -> List.of();
        };
    }

    private void constructInto(Context built, List<Value> items, boolean asWritten) {
        List<AnyWordValue> waiting = new ArrayList<>();
        for (Value item : items) {
            if (item instanceof SetWordValue name) {
                waiting.add(name);
                continue;
            }
            Value held = asWritten ? item : readNamedConstant(item);
            if (!asWritten && held instanceof UnsetValue) {
                held = NoneValue.none();
            }
            for (AnyWordValue name : waiting) {
                built.register(name.spelling(), held);
            }
            waiting.clear();
        }
        for (AnyWordValue name : waiting) {
            if (!asWritten || !built.holds(name.canonical())) {
                built.register(name.spelling(), NoneValue.none());
            }
        }
    }

    private Value readNamedConstant(Value value) {
        if (!(value instanceof WordValue word)) {
            return value;
        }
        return switch (word.canonical()) {
            case "none" -> NoneValue.none();
            case "true", "on", "yes" -> LogicValue.of(true);
            case "false", "off", "no" -> LogicValue.of(false);
            default -> value;
        };
    }

}
