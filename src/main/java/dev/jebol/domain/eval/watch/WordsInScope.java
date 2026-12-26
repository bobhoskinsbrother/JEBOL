package dev.jebol.domain.eval.watch;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ContextSlot;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

final class WordsInScope {

    private static final Set<String> WORDS_JEBOL_GIVES_EVERY_SCRIPT = Set.of("system", "rebol", "lib-local", "self");
    private static final String REFINEMENT_BEFORE_LOCALS = "local";

    private final Context script;
    private final Context library;

    private final Map<Context, Context> functionsWords = new IdentityHashMap<>();
    private final Map<String, Context> boundInCode = new HashMap<>();
    private final List<Context> loopsAndFunctions = new ArrayList<>();
    private final List<Context> objects = new ArrayList<>();
    private final Set<Object> walked = Collections.newSetFromMap(new IdentityHashMap<>());

    WordsInScope(Evaluator evaluator, List<OpenBlock> blocksInnermostFirst) {
        this.script = evaluator.findUserContext();
        this.library = evaluator.systemContext();
        List<OpenBlock> scripts = new ArrayList<>(blocksInnermostFirst);
        scripts.removeIf(open -> !open.code().storage().knowsItsSource());
        scripts.forEach(open -> open.bodyOf().ifPresent(this::viewWords));
        scripts.forEach(this::collect);
    }

    private void viewWords(Evaluator.OpenCall call) {
        Context view = call.locals().copySharingSlots();
        functionsWords.put(call.locals(), view);
        functionsWords.put(call.function().declaredWords(), view);
    }

    private void collect(OpenBlock open) {
        collectBindings(open.code().atIndex(1));
        open.bodyOf().ifPresent(call -> loopsAndFunctions.add(functionsWords.get(call.locals())));
    }

    private void collectBindings(AnyBlockValue code) {
        if (!walked.add(code.storage())) {
            return;
        }
        for (Value item : code.remaining()) {
            if (item instanceof AnyWordValue word && word.isBound()) {
                noteBinding(word.canonical(), word.binding());
            } else if (item instanceof AnyBlockValue nested) {
                collectBindings(nested.atIndex(1));
            }
        }
    }

    private void noteBinding(String canonical, Context binding) {
        Context functions = functionsWords.get(binding);
        boundInCode.putIfAbsent(canonical, functions == null ? binding : functions);
        if (functions != null || binding == script || binding == library || binding.holdsFunctionDeclaration()
                || !walked.add(binding)) {
            return;
        }
        (binding.isSelfless() ? loopsAndFunctions : objects).add(binding);
    }

    Optional<ContextSlot> findSlot(WordScope scope, String spelling) {
        return Optional.ofNullable(findSlots(scope).get(Context.canonicalise(spelling)));
    }

    private Optional<Context> findContextHolding(String canonical) {
        Context named = boundInCode.get(canonical);
        if (named != null && named.holds(canonical)) {
            return Optional.of(named);
        }
        List<Context> innermostFirst = new ArrayList<>(loopsAndFunctions);
        innermostFirst.addAll(objects);
        return innermostFirst.stream().filter(words -> words.holds(canonical)).findFirst();
    }

    AnyBlockValue bind(AnyBlockValue code) {
        for (int at = 1; at <= code.storageLength(); at++) {
            Value item = code.storage().at(at);
            if (item instanceof AnyWordValue word) {
                Optional<Context> holding = findContextHolding(word.canonical());
                if (holding.isPresent()) {
                    code.storage().rebindAt(at, word.bindTo(holding.get()));
                }
            } else if (item instanceof AnyBlockValue nested) {
                bind(nested);
            }
        }
        return code;
    }

    List<NamedValue> list(WordScope scope) {
        List<NamedValue> words = new ArrayList<>();
        findSlots(scope).values().forEach(slot -> words.add(new NamedValue(slot.spelling(), slot.value())));
        return words;
    }

    private Map<String, ContextSlot> findSlots(WordScope scope) {
        return switch (scope) {
            case CALL -> {
                Map<String, ContextSlot> slots = collectSlots(loopsAndFunctions);
                slots.remove(REFINEMENT_BEFORE_LOCALS);
                yield slots;
            }
            case OBJECT -> collectSlots(objects);
            case SCRIPT -> {
                Map<String, ContextSlot> slots = collectSlots(List.of(script));
                slots.values().removeIf(slot -> !isScriptsOwn(slot));
                yield slots;
            }
        };
    }

    private static Map<String, ContextSlot> collectSlots(List<Context> innermostFirst) {
        Map<String, ContextSlot> slots = new LinkedHashMap<>();
        innermostFirst.forEach(words -> words.slots().forEach(slot -> slots.putIfAbsent(slot.canonical(), slot)));
        return slots;
    }

    private boolean isScriptsOwn(ContextSlot slot) {
        return !(slot.value() instanceof UnsetValue)
                && !WORDS_JEBOL_GIVES_EVERY_SCRIPT.contains(slot.canonical())
                && !(library.holds(slot.canonical())
                        && library.findSlotFor(slot.canonical()).value() == slot.value());
    }
}
