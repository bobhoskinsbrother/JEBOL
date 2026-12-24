package org.jebol.domain.eval.watch;

import org.jebol.domain.eval.Binder;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.HaltRequested;
import org.jebol.domain.eval.Outcome;
import org.jebol.domain.read.TranscodeResult;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BlockStorage;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.ContextSlot;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;

public final class PausedCall {

    private static final String FUNCTION_WITHOUT_NAME = "function";

    private final Evaluator evaluator;
    private final OpenBlock place;
    private final Optional<Evaluator.OpenCall> function;
    private final WordsInScope scope;

    PausedCall(Evaluator evaluator, OpenBlock place, Optional<Evaluator.OpenCall> function,
            List<OpenBlock> blocksInnermostFirst) {
        this.evaluator = evaluator;
        this.place = place;
        this.function = function;
        this.scope = new WordsInScope(evaluator, blocksInnermostFirst);
    }

    public String name() {
        return function
                .map(open -> open.isCalledByWord() ? open.name() : FUNCTION_WITHOUT_NAME)
                .orElseGet(() -> file().substring(file().lastIndexOf('/') + 1));
    }

    public String file() {
        return place.file();
    }

    public int line() {
        return place.line();
    }

    public BlockStorage block() {
        return place.code().storage();
    }

    public int position() {
        return place.position();
    }

    public Optional<Context> functionsWords() {
        return function.map(Evaluator.OpenCall::locals);
    }

    public List<NamedValue> words() {
        return scope.listCallsWords();
    }

    public List<NamedValue> scriptWords() {
        return scope.listScriptsWords();
    }

    public Evaluation evaluate(String source) {
        TranscodeResult read = evaluator.read(source);
        if (!read.succeeded()) {
            return new Evaluation.Refused(evaluator.speakHere(read.error().orElseThrow()));
        }
        Context script = evaluator.findUserContext();
        AnyBlockValue code = scope.bind(Binder.bindAndDefine(read.values().orElseThrow(), script));
        try {
            return switch (evaluator.evaluate(code, script)) {
                case Outcome.Completed completed -> new Evaluation.Gave(completed.result());
                case Outcome.Raised raised -> new Evaluation.Refused(evaluator.speakHere(raised.failure()));
            };
        } catch (HaltRequested halted) {
            return new Evaluation.Halted();
        }
    }

    public Evaluation set(String word, String source) {
        Optional<ContextSlot> slot = scope.findSlot(word);
        if (slot.isEmpty()) {
            return refuse(Raised.of(EvaluationFailure.NO_VALUE, WordValue.of(word)).error());
        }
        Evaluation evaluated = evaluate(source);
        if (evaluated instanceof Evaluation.Gave gave) {
            try {
                slot.get().requireAssignable();
                slot.get().setValue(gave.value());
            } catch (Raised refused) {
                return refuse(refused.error());
            }
        }
        return evaluated;
    }

    private Evaluation refuse(ErrorValue error) {
        return new Evaluation.Refused(evaluator.speakHere(error));
    }
}
