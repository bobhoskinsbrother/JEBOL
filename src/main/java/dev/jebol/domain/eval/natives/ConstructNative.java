package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Binder;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.read.HeaderFieldScanner;
import dev.jebol.domain.value.*;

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
            AnyBlockValue items = readItemsFrom(arguments.get(0));
            items.setWordsFromHere().forEach(built::refuseFieldSpeltLikeItsOwnSelf);
            if (refinements.contains("with")
                    && arguments.size() > WHERE_PROTOTYPE_ARRIVES
                    && arguments.get(WHERE_PROTOTYPE_ARRIVES)
                            instanceof ObjectValue(Context prototype)) {
                prototype.listEverySlot().forEach(slot -> built.registerCopy(slot, slot.value()));
            }
            built.registerMissing(items.setWordsFromHere());
            Binder.bindWordsTargetHolds(items, built, Binder.TOP_LEVEL_ONLY);
            constructInto(built, items.remaining(), refinements.contains("only"));
            return constructed;
        };
    }

    private AnyBlockValue readItemsFrom(Value body) {
        return switch (body) {
            case AnyBlockValue block -> block;
            case AnyStringValue text -> BlockValue.of(HeaderFieldScanner.scan(text.text()));
            case BinaryValue bytes -> BlockValue.of(HeaderFieldScanner.scan(
                    new String(bytes.octetsFromHere(), StandardCharsets.UTF_8)));
            default -> BlockValue.of(List.of());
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
                assign(built.register(name.spelling()), held);
            }
            waiting.clear();
        }
        for (AnyWordValue name : waiting) {
            if (!asWritten || !built.holds(name.canonical())) {
                assign(built.register(name.spelling()), NoneValue.none());
            }
        }
    }

    private void assign(ContextSlot slot, Value held) {
        slot.requireAssignable();
        slot.setValue(held);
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
