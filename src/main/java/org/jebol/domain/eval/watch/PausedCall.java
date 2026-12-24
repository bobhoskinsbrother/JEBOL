package org.jebol.domain.eval.watch;

import org.jebol.domain.eval.Binder;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.HaltRequested;
import org.jebol.domain.eval.Outcome;
import org.jebol.domain.read.TranscodeResult;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BlockStorage;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.ContextSlot;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.GetWordValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.ParenValue;
import org.jebol.domain.value.PathValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.SetPathValue;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;

public final class PausedCall {

    private static final String FUNCTION_WITHOUT_NAME = "function";
    private static final String WHOLE = "value";
    private static final String WRITTEN = "written";

    private final Evaluator evaluator;
    private final OpenBlock place;
    private final int blocksInsidePlace;
    private final Optional<Evaluator.OpenCall> function;
    private final WordsInScope scope;

    PausedCall(Evaluator evaluator, OpenBlock place, int blocksInsidePlace, Optional<Evaluator.OpenCall> function,
            List<OpenBlock> blocksInnermostFirst) {
        this.evaluator = evaluator;
        this.place = place;
        this.blocksInsidePlace = blocksInsidePlace;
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

    public List<NamedValue> words(WordScope of) {
        return scope.list(of);
    }

    public Evaluation evaluate(String source) {
        TranscodeResult read = evaluator.read(source);
        if (!read.succeeded()) {
            return new Evaluation.Refused(evaluator.speakHere(read.error().orElseThrow()));
        }
        Context script = evaluator.findUserContext();
        return run(scope.bind(Binder.bindAndDefine(read.values().orElseThrow(), script)), script);
    }

    private Evaluation run(AnyBlockValue code, Context context) {
        return evaluator.tracing().suspendDuring(
                () -> runUntraced(code, context),
                () -> evaluator.countCallsOpenOutside(blocksInsidePlace));
    }

    private Evaluation runUntraced(AnyBlockValue code, Context context) {
        try {
            return switch (evaluator.evaluate(code, context)) {
                case Outcome.Completed completed -> new Evaluation.Gave(completed.result());
                case Outcome.Raised raised -> new Evaluation.Refused(evaluator.speakHere(raised.failure()));
            };
        } catch (HaltRequested halted) {
            return new Evaluation.Halted();
        }
    }

    public Evaluation set(WordScope of, String word, String source) {
        Optional<ContextSlot> slot = scope.findSlot(of, word);
        if (slot.isEmpty()) {
            return refuse(Raised.of(EvaluationFailure.NO_VALUE, WordValue.of(word)));
        }
        return switch (evaluate(source)) {
            case Evaluation.Gave gave when gave.value() instanceof UnsetValue ->
                    refuse(Raised.of(EvaluationFailure.NEED_VALUE, SetWordValue.of(word)));
            case Evaluation.Gave gave -> store(slot.get(), gave);
            case Evaluation other -> other;
        };
    }

    private Evaluation store(ContextSlot slot, Evaluation.Gave given) {
        try {
            slot.requireAssignable();
            slot.setValue(given.value());
            return given;
        } catch (Raised refused) {
            return refuse(refused);
        }
    }

    public Evaluation setPart(Value whole, Value selector, String source) {
        Evaluation evaluated = evaluate(source);
        return evaluated instanceof Evaluation.Gave gave
                ? writePart(whole, selector, gave.value())
                : evaluated;
    }

    private Evaluation writePart(Value whole, Value selector, Value written) {
        Context holder = Context.root();
        holder.register(WHOLE, whole);
        holder.register(WRITTEN, written);
        boolean standsInPath = selector instanceof AnyWordValue || selector instanceof IntegerValue;
        AnyBlockValue path = PathValue.of(List.of(WordValue.of(WHOLE).bindTo(holder),
                standsInPath ? selector : ParenValue.of(List.of(selector))));
        return run(BlockValue.of(SetPathValue.TYPE.wrap(path.storage(), 1),
                GetWordValue.of(WRITTEN).bindTo(holder)), holder);
    }

    private Evaluation refuse(Raised refused) {
        return new Evaluation.Refused(evaluator.speakHere(refused.error()));
    }
}
