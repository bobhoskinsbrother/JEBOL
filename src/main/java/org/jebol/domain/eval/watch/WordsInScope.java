package org.jebol.domain.eval.watch;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.ContextSlot;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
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

    Optional<ContextSlot> findSlot(String spelling) {
        String canonical = Context.canonicalise(spelling);
        return findContextHolding(canonical)
                .or(() -> Optional.of(script).filter(words -> words.holds(canonical)))
                .map(words -> words.findSlotFor(canonical));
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

    List<NamedValue> listCallsWords() {
        List<NamedValue> words = new ArrayList<>();
        loopsAndFunctions.forEach(own -> words.addAll(nameEachIn(own)));
        words.removeIf(word -> word.name().equals(REFINEMENT_BEFORE_LOCALS));
        return words;
    }

    List<NamedValue> listScriptsWords() {
        List<NamedValue> words = new ArrayList<>();
        objects.forEach(object -> words.addAll(nameEachIn(object)));
        for (ContextSlot slot : script.slots()) {
            if (isScriptsOwn(slot)) {
                words.add(new NamedValue(slot.spelling(), slot.value()));
            }
        }
        return words;
    }

    private boolean isScriptsOwn(ContextSlot slot) {
        return !(slot.value() instanceof UnsetValue)
                && !WORDS_JEBOL_GIVES_EVERY_SCRIPT.contains(slot.canonical())
                && !(library.holds(slot.canonical())
                        && library.findSlotFor(slot.canonical()).value() == slot.value());
    }

    private static List<NamedValue> nameEachIn(Context words) {
        List<NamedValue> named = new ArrayList<>();
        for (ContextSlot slot : words.slots()) {
            named.add(new NamedValue(slot.spelling(), slot.value()));
        }
        return named;
    }
}
