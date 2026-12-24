package org.jebol.domain.parse;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.LoopSignal;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyFunctionValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.ContextSlot;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.LitWordValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ParenValue;
import org.jebol.domain.value.PathValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.SetPathValue;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.List;

public final class Parser {

    private final Evaluator evaluator;
    private final Context context;
    private final ParseInput input;
    private final Collecting collecting;
    private int position;
    private boolean advanced;
    private boolean blockAccepted;

    private Parser(Evaluator evaluator, Context context, ParseInput input, Collecting collecting, int position) {
        this.evaluator = evaluator;
        this.context = context;
        this.input = input;
        this.collecting = collecting;
        this.position = position;
    }

    public static Parser parseOver(Evaluator evaluator, Context context, Value given, boolean mindingCase) {
        return parseOver(evaluator, context, given,
                mindingCase || given instanceof BinaryValue, new Collecting());
    }

    private static Parser parseOver(
            Evaluator evaluator, Context context, Value given, boolean mindingCase, Collecting collecting) {
        ParseInput input = new ParseInput(given, mindingCase);
        int start = given instanceof RebolSeries series ? Math.min(series.index() - 1, input.length()) : 0;
        return new Parser(evaluator, context, input, collecting, start);
    }

    public Value answerFor(AnyBlockValue rule) {
        boolean matched;
        try {
            matched = matchesWhole(rule);
        } catch (Returned decided) {
            return decided.answer();
        } catch (LoopSignal stopped) {
            return stopped.carriesAnswer() ? stopped.answer() : NoneValue.none();
        } catch (Raised failed) {
            evaluator.traceError(failed.error());
            throw failed;
        }
        return collecting.result().orElseGet(() -> LogicValue.of(matched));
    }

    boolean matchesWhole(AnyBlockValue rule) {
        return matchSequence(rule.remaining()) && atEnd();
    }

    boolean matchSequence(List<Value> rules) {
        int reached = matchRules(rules, position);
        if (reached == ParseInput.NO_MATCH) {
            return false;
        }
        position = reached;
        return true;
    }

    int position() {
        return position;
    }

    boolean atEnd() {
        return input.reachesEndOfGiven(position);
    }

    int matchRules(List<Value> rules, int from) {
        return new RuleWalk(this, rules, from).walk();
    }

    boolean matchesNested(Value nested, AnyBlockValue rule) {
        Parser inside = parseOver(evaluator, context, nested, input.mindsCase(), collecting);
        return inside.matchSequence(rule.remaining()) && inside.input.endsGivenAt(inside.position);
    }

    ParseInput input() {
        return input;
    }

    Collecting collecting() {
        return collecting;
    }

    void noteAdvance() {
        advanced = true;
    }

    boolean hasAdvanced() {
        return advanced;
    }

    void forgetAdvance() {
        advanced = false;
    }

    void acceptBlock() {
        blockAccepted = true;
    }

    boolean takeBlockAccepted() {
        boolean accepted = blockAccepted;
        blockAccepted = false;
        return accepted;
    }

    void traceStep(Value rule, int index) {
        if (evaluator.tracing().isOn()) {
            evaluator.tracing().showParseStep(rule, input.describeFrom(index), evaluator.countCallsOpen());
        }
    }

    void printWhereWalkStands(Value nextRule, int index) {
        evaluator.findOutput().writeLine(WalkReport.describe(nextRule, input.seriesAt(index)));
    }

    Value readWord(AnyWordValue word) {
        Context holder = findHolder(word);
        if (!holder.contains(word.canonical())) {
            throw Raised.wordHasNoValue(word);
        }
        return holder.findSlotFor(word.canonical()).value();
    }

    private Context findHolder(AnyWordValue word) {
        return word.isBound() ? word.binding() : context;
    }

    Value resolve(Value item) {
        return switch (item) {
            case WordValue word when !ParseTargets.isReserved(word) -> readWord(word);
            case PathValue path -> evaluatePath(path);
            default -> item;
        };
    }

    Value evaluatePath(AnyBlockValue path) {
        Value held = readPath(path);
        return held instanceof AnyFunctionValue ? path : held;
    }

    Value readPath(AnyBlockValue path) {
        return evaluator.pathValueIn(path, context);
    }

    void assignPath(SetPathValue path, Value value) {
        evaluator.evaluateOrRaise(BlockValue.of(List.of(path, value)), context);
    }

    Value evaluateParen(ParenValue paren) {
        Value answer = evaluator.evaluateOrRaise(paren.asBlock(), context);
        input.rereadIfChanged();
        return answer;
    }

    void assign(AnyWordValue word, Value value) {
        Context holder = findHolder(word);
        ContextSlot slot = holder.contains(word.canonical())
                ? holder.findSlotFor(word.canonical())
                : holder.register(word.spelling());
        if (word instanceof SetWordValue) {
            slot.requireAssignable();
        }
        slot.setValue(value);
    }

    Value readReplacement(Value written) {
        Value replacement = switch (written) {
            case ParenValue paren -> evaluateParen(paren);
            case LitWordValue quoted when input.isBlock() -> quoted.asWord();
            default -> resolve(written);
        };
        if (replacement instanceof UnsetValue) {
            throw written instanceof AnyWordValue word
                    ? Raised.wordHasNoValue(word)
                    : Raised.of(EvaluationFailure.NO_VALUE, written);
        }
        return replacement;
    }

    void keep(List<Value> values) {
        collecting.keep(values);
        input.rereadIfChanged();
    }

    void refuseUnlessCollectable(Value target) {
        boolean suits = target instanceof AnyBlockValue
                || target instanceof AnyStringValue && input.isText()
                || target instanceof BinaryValue && input.isBinary();
        if (!suits) {
            throw Raised.of(EvaluationFailure.PARSE_INTO_TYPE);
        }
    }
}
