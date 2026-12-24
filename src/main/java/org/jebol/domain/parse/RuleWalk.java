package org.jebol.domain.parse;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.EndValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.GetPathValue;
import org.jebol.domain.value.GetWordValue;
import org.jebol.domain.value.Int32;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.ParenValue;
import org.jebol.domain.value.PathValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.SetPathValue;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

final class RuleWalk {

    private static final int NO_MATCH = ParseInput.NO_MATCH;

    private enum Step { NEXT_ITEM, MATCH, FINISH, REMOVE_TO_MARK, CHANGE_TO_MARK, LEAVE }

    private final Parser parser;
    private final ParseInput input;
    private final List<Value> rules;
    private final int start;

    private final Set<RuleFlag> flags = EnumSet.noneOf(RuleFlag.class);
    private int at;
    private int index;
    private int begin;
    private int least = 1;
    private int most = 1;
    private int markedCount;
    private AnyWordValue captureInto;
    private Value wanted;

    RuleWalk(Parser parser, List<Value> rules, int from) {
        this.parser = parser;
        this.input = parser.input();
        this.rules = rules;
        this.start = from;
        this.index = from;
        this.begin = from;
    }

    int walk() {
        while (at < rules.size()) {
            Step step = prepare(rules.get(at++));
            if (step == Step.LEAVE) {
                break;
            }
            if (step == Step.NEXT_ITEM) {
                continue;
            }
            if (step == Step.MATCH) {
                matchWanted();
            }
            finish(step);
            if (index == NO_MATCH && !startNextAlternative()) {
                break;
            }
            begin = index;
            least = 1;
            most = 1;
        }
        closeCollection();
        return index;
    }

    private boolean startNextAlternative() {
        skipToBar();
        if (at >= rules.size()) {
            return false;
        }
        at++;
        index = start;
        return true;
    }

    private void skipToBar() {
        while (at < rules.size() && !isBar(rules.get(at))) {
            at++;
        }
    }

    private static boolean isBar(Value rule) {
        return rule instanceof WordValue word && word.spelling().equals("|");
    }

    private Step prepare(Value item) {
        return switch (item) {
            case WordValue word when ParseTargets.isReserved(word) -> obey(word);
            case WordValue word -> prepareHeld(word, parser.readWord(word));
            case SetWordValue mark -> {
                refuseReserved(mark);
                parser.assign(mark, input.seriesAt(index));
                yield Step.NEXT_ITEM;
            }
            case GetWordValue mark -> {
                refuseReserved(mark);
                yield moveToMark(mark, parser.readWord(mark));
            }
            case PathValue path -> prepareValue(parser.evaluatePath(path));
            case SetPathValue path -> {
                parser.assignPath(path, input.seriesAt(index));
                yield Step.NEXT_ITEM;
            }
            case GetPathValue path -> {
                Value held = parser.readPath(path);
                ParseTargets.requireSeriesInput(path, held);
                index = input.moveTo((RebolSeries) held);
                yield Step.NEXT_ITEM;
            }
            default -> prepareValue(item);
        };
    }

    private static void refuseReserved(AnyWordValue mark) {
        if (ParseTargets.isReserved(mark)) {
            throw Raised.of(EvaluationFailure.PARSE_COMMAND, mark);
        }
    }

    private Step prepareHeld(WordValue word, Value held) {
        return input.sharesStorageWith(held) ? moveToMark(word, held) : prepareValue(held);
    }

    private Step moveToMark(AnyWordValue mark, Value held) {
        ParseTargets.requireSeriesInput(mark, held);
        index = input.moveTo((RebolSeries) held);
        if (flags.contains(RuleFlag.CHANGE)) {
            int marked = index;
            index = Math.max(begin, marked);
            begin = Math.min(begin, marked);
            markedCount = index - begin;
            return Step.CHANGE_TO_MARK;
        }
        if (!flags.isEmpty()) {
            throw Raised.of(EvaluationFailure.PARSE_RULE, mark);
        }
        begin = index;
        parser.noteAdvance();
        return Step.NEXT_ITEM;
    }

    private Step prepareValue(Value value) {
        if (value instanceof ParenValue paren) {
            parser.evaluateParen(paren);
            index = Math.min(index, input.length());
            return Step.NEXT_ITEM;
        }
        wanted = value;
        if (value instanceof IntegerValue count) {
            readCounts(count);
        }
        if (ParseTargets.canNeverMatch(wanted)) {
            throw Raised.of(EvaluationFailure.PARSE_RULE, rules.get(at - 1));
        }
        return Step.MATCH;
    }

    private void readCounts(IntegerValue count) {
        flags.add(RuleFlag.WHILE);
        least = refuseNegative(count);
        most = least;
        wanted = readCountedItem();
        if (wanted instanceof IntegerValue upper) {
            most = refuseNegative(upper);
            wanted = readCountedItem();
        }
    }

    private Value readCountedItem() {
        if (at >= rules.size()) {
            throw Raised.of(EvaluationFailure.PARSE_END, rules.get(at - 1));
        }
        return parser.resolve(rules.get(at++));
    }

    private static int refuseNegative(IntegerValue count) {
        if (count.magnitude() < 0 || count.magnitude() > Integer.MAX_VALUE) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, count);
        }
        return (int) count.magnitude();
    }

    private Step obey(WordValue command) {
        switch (command.canonical()) {
            case "|" -> {
                return Step.LEAVE;
            }
            case "while" -> {
                flags.add(RuleFlag.WHILE);
                repeatFrom(0);
            }
            case "any" -> repeatFrom(0);
            case "some" -> repeatFrom(least);
            case "opt" -> least = 0;
            case "copy" -> captureNamed(RuleFlag.COPY);
            case "set" -> captureNamed(RuleFlag.SET);
            case "not" -> {
                flags.add(RuleFlag.NOT);
                toggle(RuleFlag.NOT_ODD_TIMES);
            }
            case "and", "ahead" -> flags.add(RuleFlag.AHEAD);
            case "then" -> flags.add(RuleFlag.THEN);
            case "remove" -> {
                return prepareRemove();
            }
            case "insert" -> {
                flags.add(RuleFlag.INSERT);
                return Step.FINISH;
            }
            case "change" -> flags.add(RuleFlag.CHANGE);
            case "collect" -> startCollecting();
            case "keep" -> prepareKeep();
            case "return" -> {
                if (at < rules.size() && rules.get(at) instanceof ParenValue answer) {
                    throw new Returned(parser.evaluateParen(answer));
                }
                flags.add(RuleFlag.RETURN);
            }
            case "accept", "break" -> {
                parser.acceptBlock();
                return Step.LEAVE;
            }
            case "reject" -> {
                index = NO_MATCH;
                return Step.LEAVE;
            }
            case "fail" -> {
                index = NO_MATCH;
                return Step.FINISH;
            }
            case "if" -> {
                return testCondition();
            }
            case "limit" -> throw Raised.of(EvaluationFailure.NOT_DONE);
            case "??" -> parser.printWhereWalkStands(nextRuleOrEnd(), index);
            case "case" -> input.mindCase(true);
            case "no-case" -> input.mindCase(false);
            default -> {
                wanted = command;
                return Step.MATCH;
            }
        }
        return Step.NEXT_ITEM;
    }

    private Value nextRuleOrEnd() {
        return at < rules.size() ? rules.get(at) : EndValue.end();
    }

    private void repeatFrom(int fewest) {
        least = fewest;
        most = Integer.MAX_VALUE;
    }

    private void toggle(RuleFlag flag) {
        if (!flags.remove(flag)) {
            flags.add(flag);
        }
    }

    private void captureNamed(RuleFlag how) {
        flags.add(how);
        captureInto = ParseTargets.refuseAnythingSetAndCopyCannotWriteInto(nextRuleOrEnd());
        at++;
    }

    private Step testCondition() {
        if (at >= rules.size()) {
            throw Raised.of(EvaluationFailure.PARSE_END, EndValue.end());
        }
        if (!(rules.get(at++) instanceof ParenValue condition)) {
            throw Raised.of(EvaluationFailure.PARSE_RULE, rules.get(at - 1));
        }
        if (parser.evaluateParen(condition).isTruthy()) {
            return Step.NEXT_ITEM;
        }
        index = NO_MATCH;
        return Step.FINISH;
    }

    private Step prepareRemove() {
        flags.add(RuleFlag.REMOVE);
        if (at < rules.size() && rules.get(at) instanceof WordValue mark && !ParseTargets.isReserved(mark)
                && parser.readWord(mark) instanceof RebolSeries held && input.sharesStorageWith(held)) {
            at++;
            int marked = Math.min(held.index() - 1, input.length());
            begin = Math.min(marked, index);
            markedCount = Math.abs(index - marked);
            return Step.REMOVE_TO_MARK;
        }
        return Step.NEXT_ITEM;
    }

    private void startCollecting() {
        refuseEndAfter(at - 1);
        flags.add(RuleFlag.COLLECT);
        String destination = rules.get(at) instanceof WordValue word ? word.canonical() : "";
        switch (destination) {
            case "set" -> {
                at++;
                AnyWordValue word = ParseTargets.refuseAnythingButWordOrSetWord(nextRuleOrEnd());
                BlockValue collected = BlockValue.of(List.of());
                parser.assign(word, collected);
                writeCollectionInto(CollectTarget.insertAt(collected));
            }
            case "into" -> writeCollectionInto(CollectTarget.insertAt(readCollectable()));
            case "after" -> writeCollectionInto(CollectTarget.appendTo(readCollectable()));
            default -> parser.collecting().startResult();
        }
    }

    private RebolSeries readCollectable() {
        at++;
        AnyWordValue word = ParseTargets.refuseAnythingButWordOrGetWord(nextRuleOrEnd());
        Value target = parser.readWord(word);
        parser.refuseUnlessCollectable(target);
        return (RebolSeries) target;
    }

    private void writeCollectionInto(CollectTarget target) {
        at++;
        parser.collecting().startWritingInto(target);
    }

    private void closeCollection() {
        if (flags.remove(RuleFlag.COLLECT)) {
            parser.collecting().stop();
        }
    }

    private void prepareKeep() {
        int keepAt = at - 1;
        refuseEndAfter(keepAt);
        if (rules.get(at) instanceof WordValue word && word.canonical().equals("pick")) {
            flags.add(RuleFlag.KEEP_EACH);
            at++;
            refuseEndAfter(keepAt);
        }
        if (rules.get(at) instanceof ParenValue expression) {
            at++;
            parser.collecting().refuseUnlessOpen();
            parser.keep(List.of(parser.evaluateParen(expression)));
            return;
        }
        flags.add(RuleFlag.KEEP);
    }

    private void refuseEndAfter(int command) {
        if (at >= rules.size()) {
            throw Raised.of(EvaluationFailure.PARSE_END, rules.get(command));
        }
    }

    private void matchWanted() {
        begin = index;
        int argumentsUsed = 0;
        int matched = 0;
        while (matched < most) {
            int reached;
            if (wanted instanceof WordValue command) {
                argumentsUsed = ParseTargets.takesArgument(command) ? 1 : 0;
                reached = matchCommand(command);
            } else if (wanted instanceof BlockValue block) {
                reached = parser.matchRules(block.remaining(), index);
                if (parser.takeBlockAccepted()) {
                    index = reached;
                    break;
                }
            } else if (wanted instanceof ParenValue counted && (input.isBlock() || index < input.length())) {
                parser.evaluateParen(counted);
                reached = Math.min(index, input.length());
            } else {
                parser.traceStep(wanted, index);
                reached = input.matchValueAt(index, wanted);
            }
            if (reached == NO_MATCH) {
                index = matched < least ? NO_MATCH : index;
                break;
            }
            matched++;
            if (reached == index && !hasMovedOtherwise(matched) && !flags.contains(RuleFlag.WHILE)) {
                index = matched < least ? NO_MATCH : index;
                break;
            }
            index = reached;
        }
        at += argumentsUsed;
        if (index > input.length()) {
            index = NO_MATCH;
        }
    }

    private boolean hasMovedOtherwise(int matched) {
        if (!parser.hasAdvanced()) {
            return false;
        }
        if (matched < most) {
            parser.forgetAdvance();
        }
        return true;
    }

    private int matchCommand(WordValue command) {
        if (ParseTargets.takesArgument(command) && at >= rules.size()) {
            throw Raised.of(EvaluationFailure.PARSE_END, rules.get(at - 1));
        }
        return switch (command.canonical()) {
            case "skip" -> index < input.length() ? index + 1 : NO_MATCH;
            case "end" -> index < input.length() ? NO_MATCH : input.length();
            case "to" -> seek(false);
            case "thru" -> seek(true);
            case "quote" -> input.matchLiteralAt(index, readQuoted(rules.get(at)));
            case "into" -> matchInto();
            default -> throw refuseCommand();
        };
    }

    private Raised refuseCommand() {
        return Raised.of(EvaluationFailure.PARSE_RULE, rules.get(at - 1));
    }

    private Value readQuoted(Value written) {
        return written instanceof ParenValue paren ? parser.evaluateParen(paren) : written;
    }

    private int matchInto() {
        if (!(parser.resolve(rules.get(at)) instanceof BlockValue inner)) {
            throw refuseCommand();
        }
        if (!input.isBlock() || index >= input.length()) {
            return NO_MATCH;
        }
        Value nested = input.itemAt(index);
        boolean canBeParsed = nested instanceof AnyBlockValue || nested instanceof AnyStringValue
                || nested instanceof BinaryValue;
        return canBeParsed && parser.matchesNested(nested, inner) ? index + 1 : NO_MATCH;
    }

    private int seek(boolean past) {
        Value target = parser.resolve(rules.get(at));
        if (target instanceof IntegerValue place) {
            long sought = past ? Int32.read(place) : Int32.read(place) - 1L;
            return sought < 0 || sought > input.length() ? input.length() : (int) sought;
        }
        if (target instanceof WordValue word && word.canonical().equals("end")) {
            return input.length();
        }
        if (target instanceof BlockValue targets) {
            return seekAnyOf(targets.remaining(), past);
        }
        return input.isBlock()
                ? input.seekItem(index, target, past)
                : input.seekText(index, target, past).orElseThrow(() -> rules.get(at) instanceof WordValue word && !ParseTargets.isReserved(word)
                        ? Raised.of(EvaluationFailure.PARSE_RULE, target)
                        : refuseCommand());
    }

    private int seekAnyOf(List<Value> targets, boolean past) {
        for (int from = index; from <= input.length(); from++) {
            int here = 0;
            while (here < targets.size()) {
                boolean seeksEnd = targets.get(here) instanceof WordValue word && word.canonical().equals("end");
                boolean quoted = targets.get(here) instanceof WordValue word && word.canonical().equals("quote");
                here += quoted ? 1 : 0;
                int reached = seeksEnd ? matchEnd(from) : matchTarget(targets, here, quoted, from);
                here++;
                boolean hasAction = here < targets.size() && targets.get(here) instanceof ParenValue;
                if (reached != NO_MATCH) {
                    if (hasAction) {
                        parser.evaluateParen((ParenValue) targets.get(here));
                    }
                    return past ? reached : from;
                }
                here += hasAction ? 1 : 0;
                if (here < targets.size() && !isBar(targets.get(here))) {
                    throw Raised.of(EvaluationFailure.PARSE_RULE, targets.get(here));
                }
                here++;
            }
        }
        return NO_MATCH;
    }

    private int matchEnd(int from) {
        return from >= input.length() ? input.length() : NO_MATCH;
    }

    private int matchTarget(List<Value> targets, int here, boolean quoted, int from) {
        if (here >= targets.size()) {
            throw Raised.of(EvaluationFailure.PARSE_RULE, EndValue.end());
        }
        Value written = targets.get(here);
        if (!quoted && written instanceof WordValue command && ParseTargets.isReserved(command)) {
            throw Raised.of(EvaluationFailure.PARSE_RULE, written);
        }
        Value target = quoted ? readQuoted(written) : parser.resolve(written);
        if (input.isBlock() && !(target instanceof AnyBlockValue)) {
            parser.traceStep(target, from);
        }
        return input.matchTargetAt(from, target)
                .orElseThrow(() -> Raised.of(EvaluationFailure.PARSE_RULE, target));
    }

    private void finish(Step step) {
        if (flags.contains(RuleFlag.NOT) && step != Step.REMOVE_TO_MARK && step != Step.CHANGE_TO_MARK) {
            index = flags.contains(RuleFlag.NOT_ODD_TIMES) && index != NO_MATCH ? NO_MATCH : begin;
        }
        if (index == NO_MATCH) {
            if (flags.contains(RuleFlag.THEN)) {
                skipToBar();
                at = Math.min(at + 1, rules.size());
            }
        } else {
            finishMatched(step);
        }
        closeCollection();
        flags.clear();
        captureInto = null;
    }

    private void finishMatched(Step step) {
        int from = Math.min(begin, index);
        int to = index;
        if (step == Step.CHANGE_TO_MARK) {
            putIn(markedCount);
        } else if (step == Step.REMOVE_TO_MARK) {
            remove(begin + markedCount);
        } else {
            capture(from, to);
            keep(from, to);
            closeCollection();
            if (flags.contains(RuleFlag.RETURN)) {
                throw new Returned(input.sliceBetween(from, to));
            }
            if (flags.contains(RuleFlag.REMOVE)) {
                remove(to);
            }
            if (flags.contains(RuleFlag.INSERT) || flags.contains(RuleFlag.CHANGE)) {
                putIn(flags.contains(RuleFlag.INSERT) ? 0 : to - from);
            }
        }
        if (flags.contains(RuleFlag.AHEAD)) {
            index = begin;
        }
    }

    private void capture(int from, int to) {
        if (flags.contains(RuleFlag.COPY)) {
            parser.assign(captureInto, input.sliceBetween(from, to));
        } else if (flags.contains(RuleFlag.SET)) {
            parser.assign(captureInto, input.firstItemBetween(from, to));
        }
    }

    private void keep(int from, int to) {
        if (!flags.contains(RuleFlag.KEEP)) {
            return;
        }
        if (flags.contains(RuleFlag.COPY)) {
            parser.keep(List.of(input.sliceBetween(from, to)));
        } else if (to > from) {
            parser.keep(flags.contains(RuleFlag.KEEP_EACH)
                    ? input.elementsBetween(from, to)
                    : List.of(input.oneOrSliceBetween(from, to)));
        }
    }

    private void remove(int to) {
        input.removeBetween(begin, to);
        parser.noteAdvance();
        index = begin;
    }

    private void putIn(int howMany) {
        ValueToPutIn written = ValueToPutIn.readFrom(rules, at);
        at = written.slot() + 1;
        Value replacement = parser.readReplacement(rules.get(written.slot()));
        index = input.replaceBetween(begin, begin + howMany, replacement, written.whole());
        parser.noteAdvance();
    }
}
