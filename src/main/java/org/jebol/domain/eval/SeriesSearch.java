package org.jebol.domain.eval;

import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.TagValue;
import org.jebol.domain.value.BitsetValue;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.CharacterValue;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.HandleValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.TypesetValue;
import org.jebol.domain.value.Value;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class SeriesSearch {

    private final RebolSeries series;
    private final Value wanted;
    private final Set<String> refinements;
    private final int limit;
    private final long stride;
    private final Wildcards wildcards;
    private Optional<List<Value>> needle = Optional.empty();
    private Optional<int[]> searchedCharacters = Optional.empty();
    private Optional<int[]> patternCharacters = Optional.empty();

    public SeriesSearch(
            RebolSeries series, Value wanted, Set<String> refinements,
            Optional<Value> part, Optional<Value> skip, Optional<Value> wild) {
        this.series = series;
        this.wanted = series instanceof AnyStringValue ? formNeedle(wanted) : wanted;
        this.refinements = refinements;
        this.stride = skip.map(size -> ((IntegerValue) size).magnitude()).orElse(1L);
        this.limit = part.map(range -> (int) series.countUpTo(range))
                .orElse(Integer.MAX_VALUE);
        this.wildcards = Wildcards.STARS_AND_QUESTION_MARKS.overrideWith(wild);
    }

    private static Value formNeedle(Value wanted) {
        return wanted instanceof AnyStringValue || wanted instanceof CharacterValue || wanted instanceof BitsetValue
                ? wanted
                : StringValue.of(Molder.form(wanted));
    }

    public int findPosition() {
        if (refinements.contains("skip") && stride < 1 && series instanceof AnyBlockValue) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, IntegerValue.of(stride));
        }
        if (seeksEmptyRun() || stride == 0) {
            return -1;
        }
        if (stride < 0 && !refinements.contains("reverse") && !refinements.contains("last")) {
            int here = series.index() - 1;
            return here < end() && matchesHere(series.viewItemsFromHead(), here, end()) ? here + 1 : -1;
        }
        boolean forcedToSingleStep = refinements.contains("reverse")
                || refinements.contains("last");
        return forcedToSingleStep || stride == 1
                ? matchPosition()
                : matchPositionInRecords();
    }

    private boolean seeksEmptyRun() {
        if (searchesForValueRun()) {
            return needleRun().isEmpty();
        }
        boolean seriesOfCharactersOrBytes = series instanceof AnyStringValue || series instanceof BinaryValue;
        boolean runOfCharactersOrBytes = wanted instanceof AnyStringValue || wanted instanceof BinaryValue;
        return seriesOfCharactersOrBytes && runOfCharactersOrBytes
                && ((RebolSeries) wanted).lengthFromHere() == 0;
    }

    private boolean searchesForValueRun() {
        return !refinements.contains("only")
                && (wanted instanceof BlockValue
                        || series instanceof AnyBlockValue && wanted instanceof AnyBlockValue);
    }

    private List<Value> needleRun() {
        if (needle.isEmpty()) {
            needle = Optional.of(((AnyBlockValue) wanted).remaining());
        }
        return needle.get();
    }

    public int end() {
        return limit < 0
                ? series.storageLength()
                : (int) Math.min(series.storageLength(), (long) series.index() - 1 + limit);
    }

    private boolean matchesPattern() {
        return series instanceof AnyStringValue && refinements.contains("any");
    }

    private int findPatternEnd(int from, int end) {
        if (searchedCharacters.isEmpty()) {
            searchedCharacters = Optional.of(((AnyStringValue) series.head()).text().codePoints().toArray());
            patternCharacters = Optional.of(Molder.form(wanted).codePoints().toArray());
        }
        return wildcards.findPatternEnd(searchedCharacters.get(), from, end,
                patternCharacters.orElseThrow(), refinements.contains("case"));
    }

    public int measureLengthMatchedAt(int found) {
        if (matchesPattern()) {
            int from = found - 1;
            int reached = findPatternEnd(from, end());
            return reached < 0 ? 1 : reached - from;
        }
        if (wanted instanceof BitsetValue) {
            return 1;
        }
        if (series instanceof BinaryValue && wanted instanceof BinaryValue run) {
            return run.lengthFromHere();
        }
        if (series instanceof BinaryValue
                && (wanted instanceof CharacterValue || wanted instanceof AnyStringValue)) {
            return needleOctets().size();
        }
        if (series instanceof AnyBlockValue && searchesForValueRun()) {
            return needleRun().size();
        }
        return series instanceof AnyStringValue
                ? countCharactersIn(Molder.form(wanted))
                : 1;
    }

    private int matchPosition() {
        boolean lookingBehind = refinements.contains("reverse");
        boolean takingLast = refinements.contains("last");
        List<Value> items = series.viewItemsFromHead();
        int here = series.index() - 1;
        int end = end();
        int step = 1;
        int start = here;
        int at = here;
        if (lookingBehind || takingLast) {
            step = -1;
            if (takingLast) {
                at = end - needleWidth();
            } else {
                start = 0;
                at = here - 1;
            }
        }
        for (; at >= start && at < end; at += step) {
            if (matchesHere(items, at, end)) {
                return at + 1;
            }
            if (refinements.contains("match")) {
                break;
            }
        }
        return -1;
    }

    private int needleWidth() {
        if (refinements.contains("only")) {
            return 1;
        }
        if (series instanceof AnyBlockValue) {
            return searchesForValueRun()
                    ? needleRun().size()
                    : 1;
        }
        if (wanted instanceof BitsetValue) {
            return 1;
        }
        if (wanted instanceof CharacterValue && !(series instanceof BinaryValue)) {
            return 1;
        }
        return needleItems().size();
    }

    private boolean matchesHere(List<Value> items, int at, int end) {
        if (matchesPattern()) {
            return findPatternEnd(at, end) >= 0;
        }
        if ((wanted instanceof Datatype || wanted instanceof TypesetValue)
                && !refinements.contains("only")) {
            return wanted instanceof Datatype represents
                    ? items.get(at).datatype() == represents
                    : ((TypesetValue) wanted).holds(items.get(at).datatype());
        }
        if (searchesForValueRun()) {
            return runMatchesAt(items, at, needleRun());
        }
        if (refinements.contains("same")
                && !(series instanceof AnyStringValue)
                && !(series instanceof BinaryValue)) {
            return refinements.contains("only")
                    ? Comparison.isSameValue(items.get(at), wanted)
                    : hasSameRunAt(items, at);
        }
        if (series instanceof AnyStringValue || series instanceof BinaryValue) {
            return textRunMatchesAt(items, at);
        }
        if (wanted instanceof BitsetValue members) {
            return items.get(at) instanceof CharacterValue(int codepoint)
                    && members.holds(codepoint);
        }
        return matches(items.get(at), wanted, refinements.contains("case"));
    }

    private static boolean holdsItem(BitsetValue members, Value item) {
        return switch (item) {
            case CharacterValue(int codepoint) -> members.holds(codepoint);
            case IntegerValue(long octet) -> members.holds((int) octet);
            default -> false;
        };
    }

    private boolean textRunMatchesAt(List<Value> items, int at) {
        if (wanted instanceof BitsetValue members) {
            return holdsItem(members, items.get(at));
        }
        List<Value> run = needleItems();
        if (at + run.size() > items.size()) {
            return false;
        }
        boolean mindingCase = refinements.contains("case") || refinements.contains("same");
        for (int step = 0; step < run.size(); step++) {
            if (!matches(items.get(at + step), run.get(step), mindingCase)) {
                return false;
            }
        }
        return true;
    }

    private List<Value> needleOctets() {
        if (wanted instanceof CharacterValue(int codepoint) && codepoint <= 0xFF) {
            return List.of(IntegerValue.of(codepoint));
        }
        String text = switch (wanted) {
            case CharacterValue(int codepoint) -> new String(Character.toChars(codepoint));
            case TagValue tag -> "<" + tag.text() + ">";
            default -> ((AnyStringValue) wanted).text();
        };
        List<Value> octets = new ArrayList<>();
        for (byte octet : text.getBytes(StandardCharsets.UTF_8)) {
            octets.add(IntegerValue.of(octet & 0xFF));
        }
        return octets;
    }

    private List<Value> needleItems() {
        if (needle.isEmpty()) {
            needle = Optional.of(readNeedleItems());
        }
        return needle.get();
    }

    private List<Value> readNeedleItems() {
        if (series instanceof BinaryValue && wanted instanceof BinaryValue bytes) {
            return bytes.listItems();
        }
        if (series instanceof BinaryValue
                && (wanted instanceof CharacterValue || wanted instanceof AnyStringValue)) {
            return needleOctets();
        }
        if (wanted instanceof CharacterValue letter) {
            return List.of(letter);
        }
        if (series instanceof BinaryValue && wanted instanceof IntegerValue byteValue) {
            return List.of(byteValue);
        }
        return Molder.form(wanted).codePoints()
                .<Value>mapToObj(series instanceof BinaryValue
                        ? IntegerValue::of
                        : CharacterValue::of).collect(Lists.snapshot());
    }

    private boolean runMatchesAt(List<Value> items, int at, List<Value> run) {
        if (at + run.size() > items.size()) {
            return false;
        }
        for (int step = 0; step < run.size(); step++) {
            Value item = items.get(at + step);
            Value sought = run.get(step);
            boolean matched = refinements.contains("same")
                    ? Comparison.isSameValue(item, sought)
                    : matches(item, sought, refinements.contains("case"));
            if (!matched) {
                return false;
            }
        }
        return true;
    }

    private boolean hasSameRunAt(List<Value> items, int at) {
        List<Value> run = searchesForValueRun()
                ? needleRun()
                : List.of(wanted);
        return runMatchesAt(items, at, run);
    }

    private int matchPositionInRecords() {
        boolean backwards = stride < 0 || refinements.contains("reverse")
                || refinements.contains("last");
        int width = (int) Math.abs(stride);
        List<Value> items = series.viewItemsFromHead();
        int from = backwards ? series.index() - 2 : series.index() - 1;
        int end = end();
        for (int at = from; at >= 0 && at < end; at += backwards ? -width : width) {
            if (matchesAtRecord(items, at, end)) {
                return at + 1;
            }
        }
        return -1;
    }

    private boolean matchesAtRecord(List<Value> items, int at, int end) {
        if (matchesPattern()) {
            return findPatternEnd(at, end) >= 0;
        }
        if (wanted instanceof BitsetValue members && series instanceof BinaryValue) {
            return holdsItem(members, items.get(at));
        }
        if (wanted instanceof BitsetValue members) {
            return items.get(at) instanceof CharacterValue(int codepoint)
                    && members.holds(codepoint);
        }
        if (searchesForValueRun()) {
            return runMatchesAt(items, at, needleRun());
        }
        if (wanted instanceof AnyStringValue needle && !refinements.contains("only")) {
            return matchesTextRunIgnoringCaseAt(items, at, needle);
        }
        return matches(items.get(at), wanted, refinements.contains("case"));
    }

    private boolean matchesTextRunIgnoringCaseAt(
            List<Value> items, int at, AnyStringValue needle) {
        int[] sought = (needle instanceof StringValue
                ? needle.text()
                : Molder.form(needle)).codePoints().toArray();
        if (at + sought.length > items.size()) {
            return false;
        }
        for (int step = 0; step < sought.length; step++) {
            if (!(items.get(at + step) instanceof CharacterValue(int codepoint))
                    || Character.toLowerCase(codepoint)
                            != Character.toLowerCase(sought[step])) {
                return false;
            }
        }
        return true;
    }

    private boolean matches(Value item, Value sought, boolean mindingCase) {
        if (item instanceof HandleValue found && sought instanceof HandleValue looking) {
            return found.compareWith(looking) == 0;
        }
        return mindingCase
                ? Comparison.areIdenticallyEqual(item, sought)
                : Comparison.areLooselyEqual(item, sought);
    }

    private int countCharactersIn(String text) {
        return text.codePointCount(0, text.length());
    }
}
