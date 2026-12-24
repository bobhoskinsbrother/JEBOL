package org.jebol.domain.parse;

import org.jebol.domain.eval.Comparison;
import org.jebol.domain.eval.SeriesContents;
import org.jebol.domain.eval.SeriesSearch;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.BitsetValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.CharacterValue;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.ImageValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.LitPathValue;
import org.jebol.domain.value.LitWordValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.PathValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.TagValue;
import org.jebol.domain.value.TypesetValue;
import org.jebol.domain.value.UnicodeCases;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.VectorValue;
import org.jebol.domain.value.WordValue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

final class ParseInput {

    static final int NO_MATCH = -1;

    private static final int LARGEST_OCTET = 0xFF;

    private static final int DESCRIBED_AT_MOST = 60;

    private final RebolSeries given;
    private RebolSeries source;
    private List<Value> items = List.of();
    private int[] codePoints = new int[0];
    private long changesRead;
    private boolean mindingCase;

    ParseInput(Value given, boolean mindingCase) {
        this.given = canBeWalked(given) ? (RebolSeries) given : BlockValue.of(List.of(given));
        this.mindingCase = mindingCase;
        moveTo(this.given);
    }

    static boolean canBeWalked(Value held) {
        return held instanceof RebolSeries && !(held instanceof GobValue);
    }

    boolean reachesEndOfGiven(int position) {
        return position >= given.storageLength();
    }

    boolean endsGivenAt(int position) {
        return position == given.storageLength();
    }

    int moveTo(RebolSeries series) {
        source = series;
        readSource();
        return Math.min(series.index() - 1, length());
    }

    void mindCase(boolean minding) {
        mindingCase = minding;
    }

    boolean mindsCase() {
        return mindingCase;
    }

    boolean isBlock() {
        return source instanceof AnyBlockValue;
    }

    boolean isBinary() {
        return source instanceof BinaryValue;
    }

    boolean isText() {
        return source instanceof AnyStringValue;
    }

    int length() {
        return isBlock() ? items.size() : codePoints.length;
    }

    boolean sharesStorageWith(Value held) {
        return held instanceof RebolSeries series && series.sharesStorageWith(source);
    }

    Value itemAt(int index) {
        return items.get(index);
    }

    String describeFrom(int index) {
        if (index >= length()) {
            return "";
        }
        return isBlock()
                ? Molder.moldFlat(itemAt(index))
                : new String(codePoints, index, Math.min(length() - index, DESCRIBED_AT_MOST));
    }

    RebolSeries seriesAt(int index) {
        return source.atIndex(index + 1);
    }

    private void readSource() {
        if (source instanceof AnyBlockValue block) {
            items = new ArrayList<>(block.atIndex(1).remaining());
        } else {
            codePoints = SeriesAsCharacters.read(source);
        }
        changesRead = countChangesAdmitted();
    }

    void rereadIfChanged() {
        if (countChangesAdmitted() != changesRead) {
            readSource();
        }
    }

    private long countChangesAdmitted() {
        return switch (source) {
            case AnyBlockValue block -> block.storage().changesAdmitted();
            case AnyStringValue text -> text.storage().changesAdmitted();
            case VectorValue numbers -> numbers.storage().changesAdmitted();
            case ImageValue picture -> picture.storage().changesAdmitted();
            default -> ((BinaryValue) source).storage().changesAdmitted();
        };
    }

    private static int[] codepointsFrom(RebolSeries series) {
        if (series instanceof AnyStringValue text) {
            return text.text().codePoints().toArray();
        }
        BinaryValue bytes = (BinaryValue) series;
        int[] octets = new int[bytes.lengthFromHere()];
        for (int at = 0; at < octets.length; at++) {
            octets[at] = bytes.storage().at(bytes.index() + at);
        }
        return octets;
    }

    int matchValueAt(int index, Value rule) {
        return isBlock() ? matchItemAt(index, rule) : matchTextAt(index, rule);
    }

    private int matchItemAt(int index, Value rule) {
        if (index >= length()) {
            return NO_MATCH;
        }
        Value here = items.get(index);
        boolean matches = switch (rule) {
            case Datatype wanted -> here.datatype() == wanted;
            case TypesetValue wanted -> wanted.holds(here.datatype());
            case BitsetValue members when here instanceof CharacterValue(int codepoint) -> members.holds(codepoint);
            case LitWordValue quoted -> here instanceof WordValue && isLike(here, quoted.asWord());
            case LitPathValue quoted -> here instanceof PathValue && isLike(here, quoted.asPath());
            default -> isLike(here, rule);
        };
        return matches ? index + 1 : NO_MATCH;
    }

    int matchLiteralAt(int index, Value wanted) {
        return isBlock() && index < length() && isLike(items.get(index), wanted) ? index + 1 : NO_MATCH;
    }

    private boolean isLike(Value here, Value wanted) {
        if (wanted instanceof PathValue path && here instanceof PathValue ours) {
            return isSamePath(ours, path);
        }
        return mindingCase
                ? Comparison.areIdenticallyEqual(here, wanted)
                : Comparison.areLooselyEqual(here, wanted);
    }

    private boolean isSamePath(AnyBlockValue here, AnyBlockValue wanted) {
        List<Value> ours = here.remaining();
        List<Value> theirs = wanted.remaining();
        if (ours.size() != theirs.size()) {
            return false;
        }
        for (int at = 0; at < ours.size(); at++) {
            boolean same = mindingCase
                    ? ours.get(at).equals(theirs.get(at))
                    : areLooselyEqual(ours.get(at), theirs.get(at));
            if (!same) {
                return false;
            }
        }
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

    private int matchTextAt(int index, Value rule) {
        if (rule instanceof NoneValue) {
            return index;
        }
        if (index >= length()) {
            return NO_MATCH;
        }
        if (rule instanceof BitsetValue members) {
            return holdsFoldingCase(members, codePoints[index]) ? index + 1 : NO_MATCH;
        }
        if (!(rule instanceof AnyStringValue || rule instanceof BinaryValue || rule instanceof CharacterValue)) {
            throw Raised.of(EvaluationFailure.PARSE_RULE, rule);
        }
        if (rule instanceof CharacterValue(int wanted)) {
            return hasSameCapital(codePoints[index], wanted) ? index + 1 : NO_MATCH;
        }
        int[] wanted = readCodepoints(rule);
        return wanted.length > 0 && holdsRunAt(wanted, index) ? index + wanted.length : NO_MATCH;
    }

    private boolean hasSameCapital(int one, int other) {
        return one == other || !mindingCase && UnicodeCases.TABLES.haveSameCapital(one, other);
    }

    private boolean holdsFoldingCase(BitsetValue members, int character) {
        return members.holds(character)
                || !mindingCase && (members.holds(UnicodeCases.TABLES.toLower(character))
                        || members.holds(UnicodeCases.TABLES.toUpper(character)));
    }

    private boolean holdsRunAt(int[] wanted, int from) {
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
        return one == other || !mindingCase && UnicodeCases.TABLES.areAlike(one, other);
    }

    private static int[] readCodepoints(Value value) {
        return switch (value) {
            case TagValue tag -> Molder.mold(tag).codePoints().toArray();
            case AnyStringValue text -> codepointsFrom(text);
            case BinaryValue bytes -> codepointsFrom(bytes);
            default -> Molder.form(value).codePoints().toArray();
        };
    }

    int seekItem(int index, Value wanted, boolean past) {
        Value sought = wanted instanceof LitWordValue quoted ? quoted.asWord() : wanted;
        int found = new SeriesSearch(seriesAt(index), sought, mindingCase ? Set.of("case") : Set.of(),
                Optional.empty(), Optional.empty(), Optional.empty()).findPosition();
        if (found < 0) {
            return NO_MATCH;
        }
        return past ? found : found - 1;
    }

    Optional<Integer> seekText(int index, Value wanted, boolean past) {
        if (!(wanted instanceof BitsetValue || wanted instanceof AnyStringValue
                || wanted instanceof BinaryValue || wanted instanceof CharacterValue)) {
            return Optional.empty();
        }
        if (wanted instanceof BitsetValue) {
            return Optional.of(seekLetterIn(index, wanted, past));
        }
        int[] run = readCodepoints(wanted);
        for (int from = index; run.length > 0 && from + run.length <= length(); from++) {
            if (holdsRunAt(run, from)) {
                return Optional.of(past ? from + run.length : from);
            }
        }
        return Optional.of(NO_MATCH);
    }

    private int seekLetterIn(int index, Value letters, boolean past) {
        for (int from = index; from < length(); from++) {
            int reached = matchTextAt(from, letters);
            if (reached != NO_MATCH) {
                return past ? reached : from;
            }
        }
        return NO_MATCH;
    }

    Optional<Integer> matchTargetAt(int index, Value target) {
        if (!canBeTarget(target)) {
            return Optional.empty();
        }
        if (isBlock()) {
            return Optional.of(matchItemAt(index, target));
        }
        if (index >= length()) {
            return Optional.of(NO_MATCH);
        }
        if (target instanceof IntegerValue(long wanted)) {
            return Optional.of(codePoints[index] == wanted ? index + 1 : NO_MATCH);
        }
        if (isBinary()) {
            return Optional.of(matchOctetsExactlyAt(index, target));
        }
        return Optional.of(startsWithSameCapital(index, target) ? matchTextAt(index, target) : NO_MATCH);
    }

    private boolean startsWithSameCapital(int index, Value target) {
        return !(target instanceof AnyStringValue text) || text instanceof TagValue || text.lengthFromHere() == 0
                || hasSameCapital(codePoints[index], text.storage().at(text.index()));
    }

    private int matchOctetsExactlyAt(int index, Value target) {
        int[] wanted = readCodepoints(target);
        int after = index + wanted.length;
        return wanted.length > 0 && after <= length()
                && Arrays.equals(codePoints, index, after, wanted, 0, wanted.length)
                ? after
                : NO_MATCH;
    }

    private boolean canBeTarget(Value target) {
        if (isBlock()) {
            return !(target instanceof AnyBlockValue);
        }
        if (isBinary()) {
            return target instanceof BinaryValue
                    || target instanceof CharacterValue(int codepoint) && codepoint <= LARGEST_OCTET
                    || target instanceof IntegerValue(long octet) && octet <= LARGEST_OCTET;
        }
        return target instanceof AnyStringValue || target instanceof CharacterValue
                || target instanceof BitsetValue || target instanceof IntegerValue;
    }

    Value sliceBetween(int from, int to) {
        if (source instanceof AnyBlockValue block) {
            return block.wrap(List.copyOf(items.subList(from, to)));
        }
        if (source instanceof AnyStringValue text) {
            return text.wrap(new String(codePoints, from, to - from));
        }
        return source.atIndex(from + 1).copyFront(to - from, false, Set.of());
    }

    Value firstItemBetween(int from, int to) {
        return from >= to ? NoneValue.none() : elementAt(from);
    }

    private Value elementAt(int index) {
        if (isBlock()) {
            return items.get(index);
        }
        return isBinary() ? IntegerValue.of(codePoints[index]) : CharacterValue.of(codePoints[index]);
    }

    Value oneOrSliceBetween(int from, int to) {
        if (to - from == 1) {
            return elementAt(from);
        }
        return isBlock() ? BlockValue.of(List.copyOf(items.subList(from, to))) : sliceBetween(from, to);
    }

    List<Value> elementsBetween(int from, int to) {
        List<Value> elements = new ArrayList<>(to - from);
        for (int at = from; at < to; at++) {
            elements.add(elementAt(at));
        }
        return elements;
    }

    void removeBetween(int from, int to) {
        switch (source) {
            case AnyBlockValue block -> block.storage().removeFrom(from + 1, to - from);
            case AnyStringValue text -> text.storage().removeFrom(from + 1, to - from);
            case VectorValue numbers -> numbers.storage().removeFrom(from + 1, to - from);
            case ImageValue picture -> picture.storage().removeFrom(from + 1, to - from);
            default -> ((BinaryValue) source).storage().removeFrom(from + 1, to - from);
        }
        readSource();
    }

    int replaceBetween(int from, int to, Value added, boolean whole) {
        if (source instanceof ImageValue picture) {
            throw Raised.cannotUseAction(picture, "insert");
        }
        removeBetween(from, to);
        return insertAt(from, added, whole);
    }

    private int insertAt(int index, Value added, boolean whole) {
        int after = index + switch (source) {
            case AnyBlockValue block -> insertItems(block, index, added, whole);
            case AnyStringValue text -> insertCharacters(text, index, added);
            case VectorValue numbers -> insertTextAsNumbers(numbers, index, added);
            default -> insertOctets((BinaryValue) source, index, added);
        };
        readSource();
        return after;
    }

    private static int insertItems(AnyBlockValue block, int index, Value added, boolean whole) {
        List<Value> putting = !whole && added instanceof AnyBlockValue spread
                ? List.copyOf(spread.remaining())
                : List.of(added);
        if (!putting.isEmpty()) {
            block.storage().spliceInAt(index + 1, putting, null, 1);
        }
        return putting.size();
    }

    private static int insertCharacters(AnyStringValue text, int index, Value added) {
        int[] characters = SeriesContents.formContribution(added).codePoints().toArray();
        text.storage().insertAllAt(index + 1, characters);
        return characters.length;
    }

    private static int insertTextAsNumbers(VectorValue numbers, int index, Value added) {
        List<Long> elements = new ArrayList<>();
        for (byte octet : SeriesContents.formContribution(added).getBytes(StandardCharsets.UTF_8)) {
            elements.add(numbers.kind().store(Byte.toUnsignedLong(octet)));
        }
        numbers.storage().insertAllAt(index + 1, elements);
        return elements.size();
    }

    private static int insertOctets(BinaryValue bytes, int index, Value added) {
        int[] octets = SeriesContents.collectOctetsContributedBy(added);
        bytes.storage().insertAllAt(index + 1, octets);
        return octets.length;
    }
}
