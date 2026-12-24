package org.jebol.domain.eval;

import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.TagValue;
import org.jebol.domain.value.BitsetValue;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.CharacterValue;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.HandleValue;
import org.jebol.domain.value.Int32;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.Molder;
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
    private final int reach;
    private final int stride;
    private final Wildcards wildcards;
    private Optional<List<Value>> needle = Optional.empty();
    private Optional<WildcardSearch.Found> patternFound = Optional.empty();

    public SeriesSearch(
            RebolSeries series, Value wanted, Set<String> refinements,
            Optional<Value> part, Optional<Value> skip, Optional<Value> wild) {
        this.series = series;
        this.wanted = series instanceof AnyStringValue ? formNeedle(wanted) : wanted;
        this.refinements = refinements;
        this.reach = series.measurePart(part).length();
        this.stride = skip.map(this::readStride).orElse(1);
        this.wildcards = Wildcards.STARS_AND_QUESTION_MARKS.overrideWith(wild);
    }

    private static Value formNeedle(Value wanted) {
        return wanted instanceof AnyStringValue || wanted instanceof CharacterValue || wanted instanceof BitsetValue
                ? wanted
                : StringValue.of(Molder.form(wanted));
    }

    private int readStride(Value size) {
        return series instanceof AnyBlockValue ? Int32.readAtLeast(1, size) : Int32.read(size);
    }

    public int findPosition() {
        if (seeksEmptyRun() || stride == 0) {
            return -1;
        }
        if (matchesPattern()) {
            return findPattern().map(found -> found.start() + 1).orElse(-1);
        }
        if (stride < 0 && !refinements.contains("reverse") && !refinements.contains("last")) {
            int here = series.index() - 1;
            return here < end() && matchesHere(series.viewItemsFromHead(), here, end()) ? here + 1 : -1;
        }
        return matchPosition();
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
        return Math.min(series.storageLength(), series.index() - 1 + reach);
    }

    private boolean matchesPattern() {
        return refinements.contains("any")
                && !(wanted instanceof TagValue)
                && (series instanceof AnyStringValue && wanted instanceof AnyStringValue
                        || series instanceof BinaryValue
                        && (wanted instanceof AnyStringValue || wanted instanceof BinaryValue));
    }

    private Optional<WildcardSearch.Found> findPattern() {
        if (patternFound.isEmpty()) {
            boolean takingLast = refinements.contains("last");
            boolean lookingBehind = !takingLast && refinements.contains("reverse");
            int here = series.index() - 1;
            int end = end();
            int[] pattern = readCharacters((RebolSeries) wanted);
            patternFound = new WildcardSearch(readCharacters(series.head()), pattern, wildcards,
                    series instanceof BinaryValue || refinements.contains("case") || refinements.contains("same"))
                    .find(lookingBehind ? 0 : here,
                            takingLast ? end - pattern.length : lookingBehind ? here - 1 : here,
                            end,
                            takingLast || lookingBehind ? -1 : stride,
                            refinements.contains("match"));
        }
        return patternFound;
    }

    private int[] readCharacters(RebolSeries read) {
        if (series instanceof AnyStringValue) {
            return ((AnyStringValue) read).text().codePoints().toArray();
        }
        byte[] octets = read.asOctets();
        int[] characters = new int[octets.length];
        for (int at = 0; at < octets.length; at++) {
            characters[at] = octets[at] & 0xFF;
        }
        return characters;
    }

    public int measureLengthMatchedAt(int found) {
        if (matchesPattern()) {
            return patternFound.map(run -> run.end() - run.start()).orElse(1);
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
        int step = stride;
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
        return matches(items.get(at), wanted, refinements.contains("case"));
    }

    private boolean holdsItem(BitsetValue members, Value item) {
        return switch (item) {
            case CharacterValue(int codepoint) ->
                    refinements.contains("case") || refinements.contains("same")
                            ? members.holds(codepoint)
                            : members.holdsEitherCaseOf(codepoint);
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
            Value item = items.get(at + step);
            Value sought = run.get(step);
            boolean matched = mindingCase
                    ? Comparison.areIdenticallyEqual(item, sought)
                    : Comparison.areAlikeInText(item, sought);
            if (!matched) {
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
