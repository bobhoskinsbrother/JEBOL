package dev.jebol.domain.eval;

import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.Value;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Predicate;

public final class BindingWalk {

    private final Context target;
    private final Predicate<AnyWordValue> isAdded;
    private final boolean deeply;
    private final Set<Object> insideNow = Collections.newSetFromMap(new IdentityHashMap<>());

    private BindingWalk(Context target, Predicate<AnyWordValue> isAdded, boolean deeply) {
        this.target = target;
        this.isAdded = isAdded;
        this.deeply = deeply;
    }

    public static BindingWalk toWordsHeldBy(Context target, boolean deeply) {
        return addingWords(target, word -> false, deeply);
    }

    public static BindingWalk addingWords(
            Context target, Predicate<AnyWordValue> isAdded, boolean deeply) {

        return new BindingWalk(target, isAdded, deeply);
    }

    public void bind(AnyBlockValue block) {
        for (int at = block.index(); at <= block.storageLength(); at++) {
            Value item = block.storage().at(at);
            if (item instanceof AnyWordValue word) {
                AnyWordValue bound = bindWord(word);
                if (bound != word) {
                    block.storage().rebindAt(at, bound);
                }
            } else if (deeply) {
                if (isInsideNow(item)) {
                    return;
                }
                bindInside(item);
            }
        }
    }

    private AnyWordValue bindWord(AnyWordValue word) {
        if (isAdded.test(word) && !target.answersAlreadyTo(word.canonical())) {
            target.register(word.spelling());
        }
        return target.bindsWordSpelt(word.canonical()) ? word.bindTo(target) : word;
    }

    private boolean isInsideNow(Value item) {
        return switch (item) {
            case AnyBlockValue nested -> insideNow.contains(nested.storage());
            case MapValue map -> insideNow.contains(map);
            default -> false;
        };
    }

    private void bindInside(Value item) {
        switch (item) {
            case AnyBlockValue nested -> {
                insideNow.add(nested.storage());
                bind(nested);
                insideNow.remove(nested.storage());
            }
            case MapValue map -> {
                insideNow.add(map);
                map.replaceEach(this::bindMember);
                insideNow.remove(map);
            }
            default -> {
            }
        }
    }

    private Value bindMember(Value member) {
        if (member instanceof AnyWordValue word) {
            return bindWord(word);
        }
        if (!isInsideNow(member)) {
            bindInside(member);
        }
        return member;
    }
}
