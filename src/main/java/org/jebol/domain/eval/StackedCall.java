package org.jebol.domain.eval;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.ContextSlot;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.RefinementValue;
import org.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class StackedCall {

    private final Value function;
    private final AnyBlockValue block;
    private final Context frame;
    private final List<String> refinements;
    private final List<Value> arguments;

    private StackedCall(Value function, AnyBlockValue block, Context frame, List<String> refinements,
            List<Value> arguments) {
        this.function = function;
        this.block = block;
        this.frame = frame;
        this.refinements = refinements;
        this.arguments = arguments;
    }

    static StackedCall withFrame(Value function, AnyBlockValue block, Context frame) {
        return new StackedCall(function, block, frame, List.of(), List.of());
    }

    static StackedCall withArguments(Value function, AnyBlockValue block, List<String> refinements,
            List<Value> arguments) {
        return new StackedCall(function, block, null, refinements, arguments);
    }

    public Value function() {
        return function;
    }

    public AnyBlockValue block() {
        return block;
    }

    public List<Value> listArguments(AnyBlockValue words) {
        return frame == null ? fillFrame(words, refinements, arguments) : readFrame(words);
    }

    private List<Value> readFrame(AnyBlockValue words) {
        List<Value> held = new ArrayList<>();
        for (Value word : words.remaining()) {
            ContextSlot slot = word instanceof AnyWordValue named ? frame.ownSlotFor(named.canonical()) : null;
            held.add(slot == null ? NoneValue.none() : slot.value());
        }
        return held;
    }

    static List<Value> fillFrame(AnyBlockValue words, List<String> refinements, List<Value> arguments) {
        List<Value> filled = new ArrayList<>();
        Iterator<Value> given = arguments.iterator();
        boolean granted = true;
        for (Value word : words.remaining()) {
            if (word instanceof RefinementValue refinement) {
                granted = refinements.contains(refinement.canonical());
                filled.add(granted ? LogicValue.yes() : NoneValue.none());
            } else {
                filled.add(granted && given.hasNext() ? given.next() : NoneValue.none());
            }
        }
        return filled;
    }
}
