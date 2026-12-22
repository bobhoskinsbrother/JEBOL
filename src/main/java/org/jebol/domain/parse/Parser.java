package org.jebol.domain.parse;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.ContextSlot;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.LitWordValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.ParenValue;
import org.jebol.domain.value.PathValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.SetPathValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.ArrayList;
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
        return position >= input.length();
    }

    int matchRules(List<Value> rules, int from) {
        return new RuleWalk(this, rules, from).walk();
    }

    boolean matchesNested(Value nested, AnyBlockValue rule) {
        return parseOver(evaluator, context, nested, input.mindsCase(), collecting).matchesWhole(rule);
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
        return evaluator.evaluateOrRaise(BlockValue.of(List.of(path)), context);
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
        slot.setValue(value);
    }

    Value readReplacement(Value written) {
        Value replacement = switch (written) {
            case ParenValue paren -> evaluateParen(paren);
            case LitWordValue quoted -> quoted.asWord();
            default -> resolve(written);
        };
        if (replacement instanceof UnsetValue) {
            throw written instanceof AnyWordValue word
                    ? Raised.wordHasNoValue(word)
                    : Raised.of(EvaluationFailure.NO_VALUE, written);
        }
        return replacement;
    }

    void deliver(Collecting.Collection collection) {
        List<Value> kept = collection.kept();
        switch (collection.destination()) {
            case RESULT -> collecting.addToResult(kept);
            case NEW_BLOCK -> {
                if (readWord(collection.word()) instanceof AnyBlockValue block) {
                    insertItems(block, block.storageLength() + 1, kept);
                }
            }
            case INTO -> insertInto(readWord(collection.word()), kept, false);
            case AFTER -> insertInto(readWord(collection.word()), kept, true);
        }
        input.rereadIfChanged();
    }

    void refuseUnlessCollectable(Value target) {
        boolean suits = target instanceof AnyBlockValue
                || target instanceof AnyStringValue && !input.isBlock() && !input.isBinary()
                || target instanceof BinaryValue && input.isBinary();
        if (!suits) {
            throw Raised.of(EvaluationFailure.PARSE_INTO_TYPE);
        }
    }

    private void insertInto(Value target, List<Value> kept, boolean past) {
        refuseUnlessCollectable(target);
        RebolSeries series = (RebolSeries) target;
        int where = past ? series.storageLength() + 1 : series.index();
        switch (series) {
            case AnyBlockValue block -> insertItems(block, where, kept);
            case AnyStringValue text -> insertText(text, where, kept);
            default -> insertOctets((BinaryValue) series, where, kept);
        }
    }

    private static void insertItems(AnyBlockValue block, int where, List<Value> kept) {
        for (int at = kept.size(); at > 0; at--) {
            block.storage().insertAt(where, kept.get(at - 1));
        }
    }

    private static void insertText(AnyStringValue text, int where, List<Value> kept) {
        StringBuilder formed = new StringBuilder();
        kept.forEach(item -> formed.append(Molder.form(item)));
        int[] codePoints = formed.toString().codePoints().toArray();
        for (int at = codePoints.length; at > 0; at--) {
            text.storage().insertAt(where, codePoints[at - 1]);
        }
    }

    private static void insertOctets(BinaryValue bytes, int where, List<Value> kept) {
        List<Integer> octets = new ArrayList<>();
        for (Value item : kept) {
            if (item instanceof IntegerValue(long magnitude)) {
                octets.add((int) magnitude);
            } else if (item instanceof BinaryValue slice) {
                for (byte octet : slice.octetsFromHere()) {
                    octets.add(octet & 0xFF);
                }
            }
        }
        bytes.storage().insertAllAt(where, octets.stream().mapToInt(Integer::intValue).toArray());
    }
}
