package dev.jebol.domain.eval;

import dev.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public final class Binder {

    private Binder() {
    }

    public static <Kind extends DefinedFunctionValue> Kind withItsBodyBound(Kind made) {
        made.declaredWords().markAsCallFrameOf(made);
        Set<String> declared = made.declareFrameSlots();
        bindEachInPlace(made.body(), made.declaredWords(), declared, NESTED_FROM_HEAD,
                Collections.newSetFromMap(new IdentityHashMap<>()));
        return made;
    }

    public static FunctionValue bindFunctionsBody(
            AnyBlockValue spec, AnyBlockValue body, Context closedOver) {

        return withItsBodyBound(new FunctionValue(
                spec,
                body,
                FunctionSpec.readParametersIn(spec),
                FunctionSpec.readLocalNamesIn(spec),
                closedOver));
    }

    public static Value cloneAndRebind(Value value, Set<Context> from, Context into) {
        return switch (value) {
            case AnyWordValue word -> word.isBound() && from.contains(word.binding())
                    ? word.bindTo(into)
                    : word;
            case AnyBlockValue block -> cloneAndRebindFromPosition(block, from, into);
            case AnyStringValue text -> text.copyAsMember(true, Copying.CLONE_DATATYPES);
            case BinaryValue bytes -> bytes.copyAsMember(true, Copying.CLONE_DATATYPES);
            case MapValue map -> {
                MapValue cloned = map.copy();
                cloned.replaceEach(member -> cloneAndRebind(member, from, into));
                yield cloned;
            }
            case DefinedFunctionValue function -> withItsBodyBound(function.makeSameKindRunning(
                    (AnyBlockValue) cloneAndRebind(function.body(), from, into), into));
            default -> value;
        };
    }

    private static AnyBlockValue cloneAndRebindFromPosition(
            AnyBlockValue block, Set<Context> from, Context into) {

        AnyBlockValue whole = block.atIndex(1);
        List<Value> copied = new ArrayList<>(whole.lengthFromHere());
        for (Value item : whole.remaining()) {
            boolean beforePosition = copied.size() < block.index() - 1;
            copied.add(beforePosition
                    ? item.copyAsMember(true, Copying.CLONE_DATATYPES)
                    : cloneAndRebind(item, from, into));
        }
        return layOutLike(whole, new BlockStorage(copied)).atIndex(block.index());
    }

    public static DefinedFunctionValue cloneFunction(DefinedFunctionValue function) {
        return withItsBodyBound(function.makeSameKindRunning(
                (AnyBlockValue) function.body().copy(true, Copying.CLONE_DATATYPES), function.closedOver()));
    }

    public static AnyBlockValue bind(AnyBlockValue block, Context context) {
        List<Value> bound = new ArrayList<>(block.lengthFromHere());
        for (Value item : block.remaining()) {
            bound.add(bindValue(item, context));
        }
        return layOutLike(block, new BlockStorage(bound));
    }

    private static AnyBlockValue layOutLike(AnyBlockValue older, BlockStorage bound) {
        bound.takeLineBreaksFrom(older.storage(), older.index());
        return older.wrap(bound);
    }

    public static AnyBlockValue bindFromHead(AnyBlockValue block, Context target, boolean deeply) {
        bindWordsTargetHolds(block.atIndex(1), target, deeply);
        return block;
    }

    public static AnyBlockValue bindWordsTargetHolds(
            AnyBlockValue block, Context target, boolean deeply) {

        BindingWalk.toWordsHeldBy(target, deeply).bind(block);
        return block;
    }

    public static final boolean ALL_WAY_DOWN = true;

    public static final boolean TOP_LEVEL_ONLY = false;

    public static AnyBlockValue bindCopyOfWhatTargetHoldsItself(
            AnyBlockValue block, Context target) {

        return bindWordsTargetHoldsInCopy(block, target, ALL_WAY_DOWN);
    }

    public static AnyBlockValue bindWordsTargetHoldsInCopy(
            AnyBlockValue block, Context target, boolean deeply) {

        return bindWordsTargetHolds(block.copyAsCode(), target, deeply);
    }

    public static void bindEachInPlace(
            AnyBlockValue block, Context context, Set<String> names) {

        bindEachInPlace(block, context, names, NESTED_FROM_POSITION,
                Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    private static final boolean NESTED_FROM_HEAD = true;

    private static final boolean NESTED_FROM_POSITION = false;

    private static void bindEachInPlace(AnyBlockValue block, Context context, Set<String> names,
                                        boolean nestedFromHead, Set<Object> alreadyWalked) {

        if (!alreadyWalked.add(block.storage())) {
            return;
        }
        for (int at = block.index(); at <= block.storageLength(); at++) {
            Value item = block.storage().at(at);
            if (item instanceof AnyWordValue word) {
                if (names.contains(word.canonical())) {
                    block.storage().rebindAt(at, word.bindTo(context));
                }
            } else {
                bindEachInside(item, context, names, nestedFromHead, alreadyWalked);
            }
        }
    }

    private static void bindEachInside(Value held, Context context, Set<String> names,
                                       boolean nestedFromHead, Set<Object> alreadyWalked) {
        if (held instanceof AnyBlockValue nested) {
            bindEachInPlace(nestedFromHead ? nested.atIndex(1) : nested,
                    context, names, nestedFromHead, alreadyWalked);
        } else if (held instanceof MapValue map && alreadyWalked.add(map)) {
            map.replaceEach(member -> {
                if (member instanceof AnyWordValue word) {
                    return names.contains(word.canonical()) ? word.bindTo(context) : word;
                }
                bindEachInside(member, context, names, nestedFromHead, alreadyWalked);
                return member;
            });
        }
    }

    public static AnyBlockValue rebindWhatNamedFunction(
            AnyBlockValue block, Context from, Context to) {

        List<Value> bound = new ArrayList<>(block.lengthFromHere());
        for (Value item : block.remaining()) {
            bound.add(rebindOneThatNamedIt(item, from, to));
        }
        return layOutLike(block, new BlockStorage(bound));
    }

    private static Value rebindOneThatNamedIt(Value value, Context from, Context to) {
        return switch (value) {
            case AnyWordValue word -> rebindWord(word, from, to);
            case AnyBlockValue nested ->
                    rebindWhatNamedFunction(nested.atIndex(1), from, to).atIndex(nested.index());
            case AnyStringValue text -> text.copyAsMember(true, Copying.CODE_DATATYPES);
            case BinaryValue bytes -> bytes.copyAsMember(true, Copying.CODE_DATATYPES);
            case MapValue map -> rebindMapValues(map, from, to);
            default -> value;
        };
    }

    private static AnyWordValue rebindWord(AnyWordValue word, Context from, Context to) {
        return word.isBound() && word.binding() == from ? word.bindTo(to) : word;
    }

    private static MapValue rebindMapValues(MapValue map, Context from, Context to) {
        map.replaceEach(member -> rebindOneThatNamedIt(member, from, to));
        return map;
    }

    private static Value bindValue(Value value, Context context) {
        return switch (value) {
            case AnyWordValue word -> bindWhereVisible(word, context);
            case AnyBlockValue block -> bind(block, context);
            case MapValue map -> {
                map.replaceEach(member -> bindValue(member, context));
                yield map;
            }
            default -> value;
        };
    }

    private static Value bindWhereVisible(AnyWordValue word, Context context) {
        Context holder = context.visibleHolderOrNone(word.canonical());
        return holder == null ? word : word.bindTo(holder);
    }

    public static AnyBlockValue bindAndDefine(AnyBlockValue block, Context context, Context library) {
        defineWords(block.remaining(), context, library);
        return bind(block, context);
    }

    public static void defineWords(List<Value> code, Context context, Context library) {
        for (Value value : code) {
            switch (value) {
                case AnyWordValue word -> {
                    if (!context.answersAlreadyTo(word.canonical())) {
                        context.register(word.spelling(), findInheritedValue(word.canonical(), context, library));
                    }
                }
                case AnyBlockValue nested -> defineWords(nested.remaining(), context, library);
                case MapValue map -> defineWords(map.flatten(), context, library);
                default -> {
                }
            }
        }
    }

    private static Value findInheritedValue(String canonical, Context context, Context library) {
        if (context.contains(canonical)) {
            return context.findSlotFor(canonical).value();
        }
        return library.contains(canonical) ? library.findSlotFor(canonical).value() : UnsetValue.unset();
    }
}
