package org.jebol.domain.parse;

import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.value.Raised;
import org.jebol.domain.eval.SeriesContents;
import org.jebol.domain.parse.keyword.ParseKeyword;
import org.jebol.domain.parse.keyword.WhenNothingFollowsIt;
import org.jebol.domain.value.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

public final class Parser implements ParseWalk {


    private static final ParseKeyword WORD_NOT = ParseKeyword.findKeywordNamed("not").orElseThrow();

    Evaluator evaluator;
    Context context;

    RebolSeries source;
    int position;
    boolean mindingCase;
    boolean blockEndedInMatch;

    Deque<List<Value>> collectionsOpenInnermostLast = new ArrayDeque<>();
    List<Value> gathered;

    public Value answerFor(AnyBlockValue rule) {
        boolean matched;
        try {
            matched = matchSequence(rule.remaining());
        } catch (Returned decided) {
            return decided.answer();
        }
        if (gathered != null) {
            return BlockValue.of(gathered);
        }
        return LogicValue.of(matched && atEnd());
    }

    public boolean matchesWhole(AnyBlockValue rule) {
        return matchSequence(rule.remaining()) && atEnd();
    }

    @Override
    public boolean atEnd() {
        return position >= inputLength();
    }

    @Override
    public boolean advanceOne() {
        if (atEnd()) {
            return false;
        }
        position++;
        return true;
    }

    boolean matchSequence(List<Value> rules) {
        int startedAt = position;
        int from = 0;
        while (from <= rules.size()) {
            int end = findAlternativeEnd(rules, from);
            List<Value> branch = from == 0 && end == rules.size() ? rules : rules.subList(from, end);
            from = end + 1;
            position = startedAt;
            try {
                if (matchAllOf(branch)) {
                    return true;
                }
            } catch (AlternativeSkipped committed) {
                from = findAlternativeEnd(rules, from) + 1;
            } catch (BlockEnded ended) {
                if (ended.endedAsMatch()) {
                    blockEndedInMatch = true;
                    return true;
                }
                position = startedAt;
                return false;
            }
        }
        position = startedAt;
        return false;
    }

    boolean matchAllOf(List<Value> rules) {
        int at = 0;
        while (at < rules.size()) {
            int consumed = matchOne(rules, at);
            if (consumed == NO_MATCH) {
                return false;
            }
            at += consumed;
        }
        return true;
    }

    private static int findAlternativeEnd(List<Value> rules, int from) {
        for (int at = from; at < rules.size(); at++) {
            if (rules.get(at) instanceof AnyWordValue word && word.spelling().equals("|")) {
                return at;
            }
        }
        return rules.size();
    }

    int applyKeyword(ParseKeyword keyword, List<Value> rules, int at) {
        Optional<Integer> refused = refuseMissingArgument(keyword, rules, at);
        return refused.isPresent() ? refused.orElseThrow() : applyKeywordThatHasWhatItNeeds(keyword, rules, at);
    }

    private Optional<Integer> refuseMissingArgument(ParseKeyword keyword, List<Value> rules, int at) {

        if (!keyword.needsSomethingAfterIt()) {
            return Optional.empty();
        }
        if (at + 1 >= rules.size()) {
            return Optional.of(answerForKeywordAlone(keyword));
        }
        if (keyword.describeWhenNothingFollows() == WhenNothingFollowsIt.RAISES_PARSE_VARIABLE) {
            findWordToWriteInto(rules, at);
        }
        if (keyword.triesRuleFirst()) {
            return Optional.empty();
        }
        return keyword.ownsRuleAfterIt() && at + keyword.slotsBeforeRuleSpan() >= rules.size() ? Optional.of(NO_MATCH) : Optional.empty();
    }

    private int answerForKeywordAlone(ParseKeyword keyword) {
        return switch (keyword.describeWhenNothingFollows()) {
            case DOES_NOT_MATCH -> NO_MATCH;
            case RAISES_PARSE_END -> throw Raised.of(EvaluationFailure.PARSE_END,
                    WordValue.of(keyword.spelling()));
            case RAISES_PARSE_END_AT_END -> throw Raised.of(EvaluationFailure.PARSE_END, EndValue.end());
            case RAISES_PARSE_VARIABLE -> throw Raised.of(EvaluationFailure.PARSE_VARIABLE, EndValue.end());
        };
    }

    @Override
    public int ruleSpan(List<Value> rules, int at) {
        if (at >= rules.size()) {
            return 1;
        }
        if (countIn(rules, at) != null) {
            int counts = countIn(rules, at + 1) != null ? 2 : 1;
            return counts + ruleSpan(rules, at + counts);
        }
        if (rules.get(at) instanceof WordValue word) {
            if (word.canonical().equals("collect") && at + 2 < rules.size() && rules.get(at + 1) instanceof WordValue keyword && ParseTargets.COLLECT_TARGET_WORDS.contains(keyword.canonical()) && rules.get(at + 2) instanceof AnyWordValue) {
                return 3 + ruleSpan(rules, at + 3);
            }
            return ParseKeyword.findKeywordNamed(word.canonical()).map(keyword -> countSlotsTakenBy(keyword, rules, at)).orElse(1);
        }
        return 1;
    }

    private int countSlotsTakenBy(ParseKeyword keyword, List<Value> rules, int at) {
        int fixed = keyword.slotsBeforeRuleSpan();
        return keyword.ownsRuleAfterIt() ? fixed + ruleSpan(rules, at + fixed) : fixed;
    }

    private static Integer refuseNegativeCount(Integer count) {
        if (count != null && count < 0) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, IntegerValue.of(count));
        }
        return count;
    }

    Integer countIn(List<Value> rules, int at) {
        if (at >= rules.size()) {
            return null;
        }
        if (rules.get(at) instanceof IntegerValue(long magnitude)) {
            return (int) magnitude;
        }
        return rules.get(at) instanceof WordValue word ? countBehind(word) : null;
    }

    Integer countBehind(AnyWordValue word) {
        Context target = word.isBound() ? word.binding() : context;
        return target.contains(word.canonical()) && target.findSlotFor(word.canonical()).value() instanceof IntegerValue(
                long magnitude
        ) ? (int) magnitude : null;
    }

    @Override
    public Value resolveWord(Value wanted) {
        if (!(wanted instanceof WordValue word)) {
            return wanted;
        }
        Context target = word.isBound() ? word.binding() : context;
        return target.contains(word.canonical()) ? target.findSlotFor(word.canonical()).value() : wanted;
    }

    boolean matchNamedRule(AnyWordValue word) {
        Context target = word.isBound() ? word.binding() : context;
        if (!target.contains(word.canonical())) {
            return false;
        }
        Value held = target.findSlotFor(word.canonical()).value();
        if (held instanceof UnsetValue || held instanceof AnyFunctionValue) {
            throw Raised.of(EvaluationFailure.PARSE_RULE, word);
        }
        return held instanceof BlockValue rule ? matchSequence(rule.remaining()) : matchValue(held);
    }

    @Override
    public int mindCaseFromHereOn(boolean minding) {
        mindingCase = minding;
        return 1;
    }

    @Override
    public void printLine(String line) {
        evaluator.findOutput().writeLine(line);
    }

    @Override
    public int negate(List<Value> rules, int at) {
        int negations = 1;
        while (isWordNot(rules, at + negations)) {
            negations++;
        }
        int ruleAt = at + negations;
        if (ruleAt >= rules.size()) {
            return NO_MATCH;
        }
        int before = position;
        boolean matched = matchOne(rules, ruleAt) != NO_MATCH;
        position = before;
        boolean negating = negations % 2 == 1;
        return negating && matched ? NO_MATCH : negations + ruleSpan(rules, ruleAt);
    }

    private static boolean isWordNot(List<Value> rules, int at) {
        return at < rules.size() && rules.get(at) instanceof WordValue word && ParseKeyword.findKeywordNamed(word.canonical()).filter(WORD_NOT::equals).isPresent();
    }

    @Override
    public int giveUpNextAlternative(List<Value> rules, int at) {
        if (matchOne(rules, at + 1) == NO_MATCH) {
            throw new AlternativeSkipped();
        }
        return 1 + ruleSpan(rules, at + 1);
    }

    @Override
    public int matchWithoutConsuming(List<Value> rules, int at) {

        int before = position;
        boolean matched = matchOne(rules, at + 1) != NO_MATCH;
        position = before;
        return matched ? 1 + ruleSpan(rules, at + 1) : NO_MATCH;
    }

    @Override
    public int optional(List<Value> rules, int at) {
        int before = position;
        if (matchOne(rules, at + 1) == NO_MATCH) {
            position = before;
        }
        return 1 + ruleSpan(rules, at + 1);
    }

    @Override
    public int repeat(List<Value> rules, int at, int leastNeeded) {
        int matched = 0;
        while (true) {
            int before = position;
            int wasLong = inputLength();
            blockEndedInMatch = false;
            if (matchOne(rules, at + 1) == NO_MATCH) {
                position = before;
                break;
            }
            matched++;
            if (blockEndedInMatch) {
                blockEndedInMatch = false;
                return 1 + ruleSpan(rules, at + 1);
            }
            if (inputUnchanged(before, wasLong)) {
                break;
            }
        }
        return matched >= leastNeeded ? 1 + ruleSpan(rules, at + 1) : NO_MATCH;
    }


    private boolean inputUnchanged(int startingPosition, int startingLength) {
        return position == startingPosition && inputLength() == startingLength;
    }

    private final boolean walkingBlock;

    private List<Value> input;

    private Parser(Evaluator evaluator, Context context, Value given) {
        this.evaluator = evaluator;
        this.context = context;
        this.walkingBlock = !(given instanceof AnyStringValue || given instanceof BinaryValue);
        this.parsing = given.datatype();
        if (walkingBlock) {
            AnyBlockValue block = given instanceof AnyBlockValue whole ? whole : null;
            this.source = block;
            this.input = new ArrayList<>(block != null ? block.remaining() : List.of(given));
        } else {
            this.source = (RebolSeries) given;
            this.walkingBytes = given instanceof BinaryValue;
            readSource();
        }
    }

    public static Parser parseOver(Evaluator evaluator, Context context, Value given, boolean mindingCase) {

        Parser parser = new Parser(evaluator, context, given);
        parser.mindingCase = mindingCase || parser.walkingBytes;
        return parser;
    }

    @Override
    public int position() {
        return position;
    }

    @Override
    public void moveTo(int where) {
        position = where;
    }

    @Override
    public void assign(AnyWordValue word, Value value) {
        if (walkingBlock) {
            assignOverBlock(word, value);
        } else {
            assignOverString(word, value);
        }
    }

    @Override
    public Value readFirstItemBetween(int from, int to) {
        return firstItem(List.copyOf(input.subList(from, to)));
    }

    @Override
    public Integer sameStorageOffset(Value item) {
        if (source == null || !(item instanceof AnyWordValue word) || !word.looksUpItsDeclaration() || (word instanceof WordValue && ParseTargets.WORDS_DIALECT_RESERVES.contains(word.canonical()))) {
            return null;
        }
        Context holder = word.isBound() ? word.binding() : context;
        if (!holder.contains(word.canonical())) {
            return null;
        }
        return holder.findSlotFor(word.canonical()).value() instanceof RebolSeries marked && marked.sharesStorageWith(source) ? marked.index() - source.index() : null;
    }

    @Override
    public void removeBetween(int from, int howMany) {
        if (walkingBlock) {
            removeSpan(from, howMany);
            return;
        }
        for (int taken = from + howMany; taken > from; taken--) {
            removeFromSource(source.index() + taken - 1);
        }
        readSource();
    }

    @Override
    public void putItemsIntoBlockAt(int where, List<Value> putting) {
        for (int added = putting.size(); added > 0; added--) {
            input.add(where, putting.get(added - 1));
            if (source != null) {
                readBlockBeingWalked().storage().insertAt(source.index() + where, putting.get(added - 1));
            }
        }
    }

    @Override
    public int putValueIntoTextAt(int where, Value added) {
        int[] units = chooseUnitsToLayIn(added);
        for (int step = 0; step < units.length; step++) {
            insertIntoSource(source.index() + where + step, units[step]);
        }
        readSource();
        return units.length;
    }

    @Override
    public void deliverCollectedTo(AnyWordValue target, List<Value> mine, boolean appending) {
        if (walkingBlock) {
            Value existing = valueOf(target);
            requireBlockTargetForParseInto(existing);
            if (existing instanceof AnyBlockValue block) {
                int where = appending ? block.storageLength() + 1 : block.index();
                for (int added = mine.size(); added > 0; added--) {
                    block.storage().insertAt(where, mine.get(added - 1));
                }
            }
            return;
        }
        deliver(target, mine, appending);
    }

    @Override
    public boolean hasNoCollectionOpen() {
        return collectionsOpenInnermostLast.isEmpty();
    }

    @Override
    public void keep(Value gathering) {
        if (!collectionsOpenInnermostLast.isEmpty()) {
            collectionsOpenInnermostLast.peek().add(gathering);
        }
    }

    @Override
    public void keepEachBetween(int from, int to) {
        if (collectionsOpenInnermostLast.isEmpty()) {
            return;
        }
        if (walkingBlock) {
            collectionsOpenInnermostLast.peek().addAll(input.subList(from, to));
            return;
        }
        for (int character = from; character < to; character++) {
            collectionsOpenInnermostLast.peek().add(walkingBytes ? IntegerValue.of(codePoints[character]) : CharacterValue.of(codePoints[character]));
        }
    }

    @Override
    public Optional<Value> readWhatMatchedBetween(int from, int to) {
        if (!walkingBlock) {
            return to > from ? Optional.of(takeOneOrSliceFrom(from)) : Optional.empty();
        }
        List<Value> matched = input.subList(from, to);
        if (matched.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(matched.size() == 1 ? Lists.first(matched) : BlockValue.of(matched));
    }

    @Override
    public void startCollecting() {
        collectionsOpenInnermostLast.push(new ArrayList<>());
    }

    @Override
    public List<Value> stopCollecting() {
        return collectionsOpenInnermostLast.pop();
    }

    @Override
    public void deliverCollected(List<Value> mine) {
        if (!collectionsOpenInnermostLast.isEmpty()) {
            collectionsOpenInnermostLast.peek().add(BlockValue.of(mine));
        } else if (gathered == null) {
            gathered = mine;
        } else {
            gathered.add(BlockValue.of(mine));
        }
    }

    @Override
    public Value inputPositionedHere() {
        return source.atIndex(source.index() + position);
    }

    @Override
    public Value evaluateParen(AnyBlockValue paren) {
        return evaluator.evaluateOrRaise(paren.asBlock(), context);
    }

    @Override
    public ParseWalk walkOver(RebolSeries nested) {
        return parseOver(evaluator, context, nested, mindingCase);
    }

    @Override
    public Value sliceBetween(int from, int to) {
        return walkingBlock ? sliceInSourceKind(List.copyOf(input.subList(from, to))) : textSliceBetween(from, to);
    }

    private AnyBlockValue readBlockBeingWalked() {
        return (AnyBlockValue) source;
    }

    @Override
    public int inputLength() {
        return walkingBlock ? inputLengthOverBlock() : inputLengthOverString();
    }

    @Override
    public int matchOne(List<Value> rules, int at) {
        return walkingBlock ? matchOneOverBlock(rules, at) : matchOneOverString(rules, at);
    }

    @Override
    public boolean matchValue(Value rule) {
        return walkingBlock ? matchValueOverBlock(rule) : matchValueOverString(rule);
    }

    private int applyKeywordThatHasWhatItNeeds(ParseKeyword keyword, List<Value> rules, int at) {
        return walkingBlock ? keyword.applyToBlock(this, rules, at) : keyword.applyToString(this, rules, at);
    }


    private Datatype parsing = BlockValue.TYPE;


    int inputLengthOverBlock() {
        return input.size();
    }

    private void refreshInputFromSource() {
        if (source == null) {
            return;
        }
        input.clear();
        input.addAll(readBlockBeingWalked().remaining());
        position = Math.min(position, input.size());
    }


    @Override
    public Value current() {
        return input.get(position);
    }

    private int seekToMark(AnyWordValue back) {
        Context holder = back.isBound() ? back.binding() : context;
        Value held = holder.contains(back.canonical()) ? holder.findSlotFor(back.canonical()).value() : NoneValue.none();
        ParseTargets.requireSeriesInput(back, held);
        if (!(held instanceof AnyBlockValue marked)) {
            return NO_MATCH;
        }
        if (!marked.sharesStorageWith(source)) {
            return NO_MATCH;
        }
        int sought = marked.index() - source.index();
        if (sought < 0 || sought > input.size()) {
            return NO_MATCH;
        }
        position = sought;
        return 1;
    }

    int matchOneOverBlock(List<Value> rules, int at) {
        Value rule = rules.get(at);
        refuseMarkSpelledAsCommand(rule);

        if (rule instanceof IntegerValue) {
            return matchCountedRule(rules, at);
        }
        if (rule instanceof SetWordValue mark) {
            assignOverBlock(mark, source == null ? BlockValue.of(input.subList(position, input.size())) : source.atIndex(source.index() + position));
            return 1;
        }
        if (rule instanceof GetWordValue back) {
            return seekToMark(back);
        }
        if (rule instanceof WordValue word) {
            OptionalInt consumed = matchKeyword(word.canonical(), rules, at);
            if (consumed.isPresent()) {
                return consumed.getAsInt();
            }
            if (countBehind(word) != null) {
                return matchCountedRule(rules, at);
            }
            return matchNamedRule(word) ? 1 : NO_MATCH;
        }
        if (rule instanceof UnsetValue || rule instanceof AnyFunctionValue) {
            throw Raised.of(EvaluationFailure.PARSE_RULE, rule);
        }
        if (rule instanceof PathValue path) {
            Value resolved = evaluator.evaluateOrRaise(BlockValue.of(List.of(path)), context);
            return matchValueOverBlock(resolved) ? 1 : NO_MATCH;
        }
        if (rule instanceof GetPathValue path) {
            ParseTargets.requireSeriesInput(path, evaluator.evaluateOrRaise(BlockValue.of(List.of(path)), context));
            return NO_MATCH;
        }
        return matchValueOverBlock(rule) ? 1 : NO_MATCH;
    }

    private int matchCountedRule(List<Value> rules, int at) {
        long least = refuseNegativeCount(countIn(rules, at));
        int countItems = 1;
        long most = least;

        Integer upper = refuseNegativeCount(countIn(rules, at + 1));
        if (upper != null) {
            most = upper;
            countItems = 2;
        }
        if (at + countItems >= rules.size()) {
            throw Raised.of(EvaluationFailure.PARSE_END, rules.get(at + countItems - 1));
        }

        int matched = 0;
        while (matched < most) {
            int before = position;
            if (matchOneOverBlock(rules, at + countItems) == NO_MATCH) {
                position = before;
                break;
            }
            matched++;
        }
        return matched >= least ? countItems + ruleSpan(rules, at + countItems) : NO_MATCH;
    }

    private OptionalInt matchKeyword(String spelling, List<Value> rules, int at) {
        Optional<ParseKeyword> keyword = ParseKeyword.findKeywordNamed(spelling);
        return keyword.isPresent() ? OptionalInt.of(applyKeyword(keyword.get(), rules, at)) : OptionalInt.empty();
    }


    @Override
    public Value chooseValueToInsert(Value written) {
        if (written instanceof ParenValue || written instanceof LitWordValue || written instanceof WordValue) {
            return replacementFor(written);
        }
        if (written instanceof PathValue path) {
            return evaluator.evaluateOrRaise(BlockValue.of(List.of(path)), context);
        }
        return written;
    }


    void removeSpan(int begin, int count) {
        for (int taken = begin + count; taken > begin; taken--) {
            input.remove(taken - 1);
            if (source != null) {
                readBlockBeingWalked().storage().removeAt(source.index() + taken - 1);
            }
        }
    }


    private void requireBlockTargetForParseInto(Value target) {
        Datatype kind = target.datatype();
        boolean holdsWhatWeParse = kind == BinaryValue.TYPE && parsing == BinaryValue.TYPE;
        if (!holdsWhatWeParse && kind != BlockValue.TYPE && kind != ParenValue.TYPE && kind != HashValue.TYPE) {
            throw Raised.of(EvaluationFailure.PARSE_INTO_TYPE);
        }
    }


    @Override
    public AnyWordValue findWordToWriteInto(List<Value> rules, int at) {
        return ParseTargets.refuseAnythingSetAndCopyCannotWriteInto(at + 1 < rules.size() ? rules.get(at + 1) : null);
    }

    Value sliceInSourceKind(List<Value> taken) {
        AnyBlockValue slice = BlockValue.of(taken);
        return source instanceof AnyBlockValue whole ? whole.wrap(taken) : slice;
    }

    Value firstItem(List<Value> taken) {
        return taken.isEmpty() ? NoneValue.none() : Lists.first(taken);
    }

    private Value valueOf(AnyWordValue word) {
        Context target = word.isBound() ? word.binding() : context;
        return target.contains(word.canonical()) ? target.findSlotFor(word.canonical()).value() : NoneValue.none();
    }

    private void assignOverBlock(AnyWordValue word, Value value) {
        Context target = word.isBound() ? word.binding() : context;
        if (!target.contains(word.canonical())) {
            target.register(word.spelling());
        }
        ContextSlot slot = target.contains(word.canonical()) ? target.findSlotFor(word.canonical()) : target.register(word.spelling());
        slot.setValue(value);
    }

    boolean matchValueOverBlock(Value rule) {
        return switch (rule) {
            case ParenValue nested -> {
                evaluator.evaluateOrRaise(nested.asBlock(), context);
                refreshInputFromSource();
                yield true;
            }
            case BlockValue nested -> matchSequence(nested.remaining());
            case BitsetValue members ->
                    !atEnd() && current() instanceof CharacterValue(int codepoint) && members.holds(codepoint) && advanceOne();
            case Datatype wanted -> matchesDatatype(wanted);
            case TypesetValue wanted -> !atEnd() && wanted.holds(current().datatype()) && advanceOne();
            case LitWordValue quoted -> matchesLiteral(quoted.asWord());
            case WordValue word -> switch (word.canonical()) {
                case "end" -> atEnd();
                case "skip" -> advanceOne();
                default -> matchNamedRule(word);
            };
            case LitPathValue path -> matchesLiteral(path.asPath());
            default -> matchesLiteral(rule);
        };
    }


    private boolean isSamePath(AnyBlockValue here, AnyBlockValue wanted) {
        List<Value> ours = here.remaining();
        List<Value> theirs = wanted.remaining();
        if (ours.size() != theirs.size()) {
            return false;
        }
        for (int at = 0; at < ours.size(); at++) {
            boolean same = mindingCase ? ours.get(at).equals(theirs.get(at)) : areLooselyEqual(ours.get(at), theirs.get(at));
            if (!same) {
                return false;
            }
        }
        return true;
    }

    private boolean matchesDatatype(Datatype wanted) {
        if (atEnd() || current().datatype() != wanted) {
            return false;
        }
        position++;
        return true;
    }

    @Override
    public boolean matchesLiteral(Value wanted) {
        if (atEnd()) {
            return false;
        }
        if (wanted instanceof IntegerValue count && !(current() instanceof IntegerValue)) {
            return false;
        }
        boolean fits = wanted instanceof PathValue path && current() instanceof PathValue here ? isSamePath(here, path) : mindingCase ? current().equals(wanted) : areLooselyEqual(current(), wanted);
        if (!fits) {
            return false;
        }
        position++;
        return true;
    }

    private static boolean areLooselyEqual(Value left, Value right) {
        if (left instanceof AnyStringValue leftText && right instanceof AnyStringValue rightText) {
            return leftText.datatype() == rightText.datatype() && leftText.equalsIgnoringCase(rightText);
        }
        if (left instanceof AnyWordValue leftWord && right instanceof AnyWordValue rightWord) {
            return leftWord.namesSameAs(rightWord);
        }
        return left.equals(right);
    }


    private int[] codePoints;

    private boolean walkingBytes;


    int inputLengthOverString() {
        return codePoints.length;
    }

    private void adoptInput(RebolSeries newInput) {
        this.source = newInput;
        this.walkingBytes = newInput instanceof BinaryValue;
        readSource();
        this.position = 0;
    }

    private long sourceChangesRead;

    private void readSource() {
        codePoints = codepointsFrom(source);
        sourceChangesRead = changesAdmittedTo(source);
    }

    private void rereadSourceIfChanged() {
        if (changesAdmittedTo(source) != sourceChangesRead) {
            readSource();
        }
    }

    private static long changesAdmittedTo(RebolSeries series) {
        return series instanceof AnyStringValue text
                ? text.storage().changesAdmitted()
                : ((BinaryValue) series).storage().changesAdmitted();
    }

    private void removeFromSource(int oneBasedIndex) {
        switch (source) {
            case AnyStringValue text0 -> text0.storage().removeAt(oneBasedIndex);
            case BinaryValue bytes -> bytes.storage().removeAt(oneBasedIndex);
            default -> {
            }
        }
    }

    private void insertIntoSource(int oneBasedIndex, int item) {
        switch (source) {
            case AnyStringValue text0 -> text0.storage().insertAt(oneBasedIndex, item);
            case BinaryValue bytes -> bytes.storage().insertAt(oneBasedIndex, item);
            default -> {
            }
        }
    }

    private static int[] codepointsFrom(RebolSeries series) {
        if (series instanceof AnyStringValue text) {
            return text.text().codePoints().toArray();
        }
        BinaryValue bytes = (BinaryValue) series;
        int[] eachByteStandingInForCodePoint = new int[bytes.lengthFromHere()];
        for (int at = 0; at < eachByteStandingInForCodePoint.length; at++) {
            eachByteStandingInForCodePoint[at] = bytes.storage().at(bytes.index() + at);
        }
        return eachByteStandingInForCodePoint;
    }


    @Override
    public Value replacementFor(Value replacement) {
        if (replacement instanceof ParenValue paren) {
            return evaluator.evaluateOrRaise(paren.asBlock(), context);
        }
        if (replacement instanceof LitWordValue word) {
            return word.asWord();
        }
        if (replacement instanceof WordValue word && !ParseTargets.WORDS_DIALECT_RESERVES.contains(word.canonical())) {
            Context holder = word.isBound() ? word.binding() : context;
            if (!holder.contains(word.canonical()) || holder.findSlotFor(word.canonical()).value() instanceof UnsetValue) {
                throw Raised.wordHasNoValue(word);
            }
            return holder.findSlotFor(word.canonical()).value();
        }
        return replacement;
    }


    private static void refuseMarkSpelledAsCommand(Value rule) {
        if ((rule instanceof SetWordValue || rule instanceof GetWordValue)
                && ParseTargets.WORDS_DIALECT_RESERVES.contains(((AnyWordValue) rule).canonical())) {
            throw Raised.of(EvaluationFailure.PARSE_COMMAND, rule);
        }
    }

    int matchOneOverString(List<Value> rules, int at) {
        Value rule = rules.get(at);
        refuseMarkSpelledAsCommand(rule);
        if (rule instanceof SetWordValue mark) {
            assignOverString(mark, source.atIndex(source.index() + position));
            return 1;
        }
        if (rule instanceof GetWordValue back) {
            Context holder = back.isBound() ? back.binding() : context;
            ParseTargets.requireSeriesInput(back, slotValue(holder, back));
            if (holder.findSlotFor(back.canonical()).value() instanceof AnyStringValue marked) {
                if (!marked.sharesStorageWith(source)) {
                    adoptInput(marked);
                    return 1;
                }
                int sought = marked.index() - source.index();
                if (sought < 0 || sought > source.lengthFromHere()) {
                    throw Raised.of(EvaluationFailure.PARSE_RULE, back);
                }
                position = sought;
                return 1;
            }
            return NO_MATCH;
        }
        if (rule instanceof WordValue word) {
            Optional<ParseKeyword> keyword = ParseKeyword.findKeywordNamed(word.canonical());
            if (keyword.isPresent()) {
                return applyKeyword(keyword.get(), rules, at);
            }
            return countBehind(word) != null ? matchRepeat(rules, at) : (matchNamedRule(word) ? 1 : NO_MATCH);
        }
        if (rule instanceof IntegerValue) {
            return matchRepeat(rules, at);
        }
        if (rule instanceof UnsetValue || rule instanceof AnyFunctionValue) {
            throw Raised.of(EvaluationFailure.PARSE_RULE, rule);
        }
        if (rule instanceof PathValue path) {
            Value resolved = evaluator.evaluateOrRaise(BlockValue.of(List.of(path)), context);
            return matchValueOverString(resolved) ? 1 : -1;
        }
        if (rule instanceof GetPathValue path) {
            return adoptInputNamedBy(path);
        }
        return matchValueOverString(rule) ? 1 : -1;
    }


    private int adoptInputNamedBy(AnyBlockValue path) {
        Value held = evaluator.evaluateOrRaise(BlockValue.of(List.of(path)), context);
        ParseTargets.requireSeriesInput(path, held);
        if (held instanceof AnyStringValue marked) {
            adoptInput(marked);
            return 1;
        }
        return NO_MATCH;
    }

    private static Value slotValue(Context holder, AnyWordValue word) {
        return holder.contains(word.canonical()) ? holder.findSlotFor(word.canonical()).value() : NoneValue.none();
    }

    private int repeatCount(List<Value> rules, int ruleAt, int least, int most, int countWidth) {

        if (ruleAt >= rules.size()) {
            throw Raised.of(EvaluationFailure.PARSE_END, rules.get(ruleAt - 1));
        }
        int startedAt = position;
        int matched = 0;
        while (matched < most) {
            int before = position;
            if (matchOneOverString(rules, ruleAt) == NO_MATCH) {
                position = before;
                break;
            }
            matched++;
        }
        if (matched < least) {
            position = startedAt;
            return NO_MATCH;
        }
        return countWidth + ruleSpan(rules, ruleAt);
    }


    @Override
    public Value readFirstCharacterMatchedFrom(int before) {
        if (position == before) {
            return NoneValue.none();
        }
        return walkingBytes ? IntegerValue.of(codePoints[before]) : CharacterValue.of(codePoints[before]);
    }


    Value takeOneOrSliceFrom(int before) {
        if (position - before != 1) {
            return textSliceBetween(before, position);
        }
        return walkingBytes ? IntegerValue.of(codePoints[before]) : CharacterValue.of(codePoints[before]);
    }

    @Override
    public Value textSliceBetween(int from, int to) {
        String taken = textBetween(from, to);
        if (!walkingBytes) {
            return source instanceof AnyStringValue text ? text.wrap(taken) : StringValue.of(taken);
        }
        int[] octets = new int[taken.length()];
        for (int at = 0; at < octets.length; at++) {
            octets[at] = taken.charAt(at);
        }
        return BinaryValue.of(octets);
    }

    private void requireStringTargetForParseInto(Value target) {
        boolean suits = target instanceof BlockValue
                || target instanceof ParenValue
                || target instanceof HashValue
                || target instanceof AnyStringValue && (source == null || source instanceof AnyStringValue)
                || target instanceof BinaryValue && (source == null || source instanceof BinaryValue);
        if (!suits) {
            throw Raised.of(EvaluationFailure.PARSE_INTO_TYPE);
        }
    }

    private void deliver(AnyWordValue word, List<Value> gathered, boolean past) {
        Context holder = word.isBound() ? word.binding() : context;
        Value target = slotValue(holder, word);
        requireStringTargetForParseInto(target);
        switch (target) {
            case AnyBlockValue existing -> {
                int where = past ? existing.storageLength() + 1 : existing.index();
                for (int added = gathered.size(); added > 0; added--) {
                    existing.storage().insertAt(where, gathered.get(added - 1));
                }
            }
            case AnyStringValue existing -> {
                StringBuilder text = new StringBuilder();
                gathered.forEach(item -> text.append(Molder.form(item)));
                int[] codePoints = text.toString().codePoints().toArray();
                int where = past ? existing.storageLength() + 1 : existing.index();
                for (int at = codePoints.length; at > 0; at--) {
                    existing.storage().insertAt(where, codePoints[at - 1]);
                }
            }
            case BinaryValue existing -> {
                List<Integer> octets = new ArrayList<>();
                for (Value item : gathered) {
                    if (item instanceof IntegerValue(long magnitude)) {
                        octets.add((int) magnitude);
                    } else if (item instanceof BinaryValue slice) {
                        for (byte octet : slice.octetsFromHere()) {
                            octets.add(octet & 0xFF);
                        }
                    }
                }
                int where = past ? existing.storageLength() + 1 : existing.index();
                existing.storage().insertAllAt(where, octets.stream().mapToInt(Integer::intValue).toArray());
            }
            default -> {
            }
        }
    }

    private void assignOverString(AnyWordValue word, Value value) {
        Context target = word.isBound() ? word.binding() : context;
        target.register(word.canonical(), value);
    }

    private int matchRepeat(List<Value> rules, int at) {
        int least = refuseNegativeCount(countIn(rules, at));
        Integer second = refuseNegativeCount(countIn(rules, at + 1));
        int ruleAt = second == null ? at + 1 : at + 2;
        return repeatCount(rules, ruleAt, least, second == null ? least : second, ruleAt - at);
    }

    boolean endOfInput() {
        return atEnd();
    }


    private boolean holdsFoldingCase(BitsetValue members, int character) {
        if (members.holds(character)) {
            return true;
        }
        if (mindingCase) {
            return false;
        }
        return members.holds(Character.toLowerCase(character)) || members.holds(Character.toUpperCase(character));
    }


    private int[] chooseUnitsToLayIn(Value value) {
        return source instanceof BinaryValue ? SeriesContents.collectOctetsContributedBy(value) : SeriesContents.collectCharactersContributedBy(value);
    }


    boolean matchValueOverString(Value rule) {
        if (rule instanceof NoneValue) {
            return true;
        }
        if (rule instanceof ParenValue nested) {
            evaluator.evaluateOrRaise(nested.asBlock(), context);
            rereadSourceIfChanged();
            position = Math.min(position, codePoints.length);
            return true;
        }
        if (rule instanceof AnyBlockValue nested) {
            return matchSequence(nested.remaining());
        }
        if (rule instanceof BitsetValue members) {
            if (position >= codePoints.length || !holdsFoldingCase(members, codePoints[position])) {
                return false;
            }
            position++;
            return true;
        }
        if (!(rule instanceof AnyStringValue || rule instanceof BinaryValue || rule instanceof CharacterValue)) {
            if (position >= codePoints.length) {
                return false;
            }
            throw Raised.of(EvaluationFailure.PARSE_RULE, rule);
        }
        int[] wanted = textOf(rule).codePoints().toArray();
        if (wanted.length == 0 || !matchesAt(wanted, position)) {
            return false;
        }
        position += wanted.length;
        return true;
    }

    private String textBetween(int from, int to) {
        return new String(codePoints, from, to - from);
    }

    private boolean matchesAt(int[] wanted, int from) {
        if (from + wanted.length > codePoints.length) {
            return false;
        }
        for (int at = 0; at < wanted.length; at++) {
            if (!isSameLetter(codePoints[from + at], wanted[at])) {
                return false;
            }
        }
        return true;
    }

    private boolean isSameLetter(int one, int other) {
        return one == other || !mindingCase && Character.toLowerCase(one) == Character.toLowerCase(other);
    }

    @Override
    public int findFirstMatchFrom(int[] needle, int from) {
        for (int at = from; at + needle.length <= codePoints.length; at++) {
            if (matchesAt(needle, at)) {
                return at;
            }
        }
        return -1;
    }

    @Override
    public String textFrom(Value value) {
        return textOf(value);
    }

    static String textOf(Value value) {
        if (value instanceof TagValue) {
            return Molder.mold(value);
        }
        if (value instanceof AnyStringValue text) {
            return text.text();
        }
        if (value instanceof BinaryValue bytes) {
            return new String(codepointsFrom(bytes), 0, bytes.lengthFromHere());
        }
        return Molder.form(value);
    }

}
