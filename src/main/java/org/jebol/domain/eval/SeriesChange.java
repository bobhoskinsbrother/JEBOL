package org.jebol.domain.eval;

import org.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

public final class SeriesChange {

    private static final int EVERY_ONE = -1;

    private final Value replacement;
    private final Set<String> refinements;
    private final Optional<Value> part;
    private final Optional<Value> dup;

    public SeriesChange(Value replacement, Set<String> refinements,
            Optional<Value> part, Optional<Value> dup) {
        this.replacement = replacement;
        this.refinements = refinements;
        this.part = part;
        dup.ifPresent(Asked::refuseCountPastInteger);
        this.dup = dup;
    }

    public Value change(Value subject) {
        if (subject instanceof StructValue struct) {
            return struct.changeBy(replacement);
        }
        if (subject instanceof ImageValue picture) {
            return picture.change(replacement, countHowManyTimesOver(),
                    refinements.contains("only"), part.orElseGet(NoneValue::none));
        }
        if (subject instanceof GobValue gob) {
            GobValue child = GobPath.requireChildWithin(gob, gob.index(), replacement);
            refuseGobChangeRefinements();
            gob.storage().insertChild(gob.index(), child);
            return gob.atIndex(gob.index() + 1);
        }
        if (part.isPresent() && subject instanceof RebolSeries stranded) {
            return replaceAcrossPart(stranded, part.get());
        }
        return switch (subject) {
            case BinaryValue bytes -> overwrite(bytes, contribution().octets());
            case AnyStringValue text -> overwrite((AnyStringValue) text.clampToTail(), contribution().text());
            case VectorValue vector -> overwrite((VectorValue) vector.clampToTail());
            case AnyBlockValue block ->
                    overwrite((AnyBlockValue) block.clampToTail(), contribution().items().remaining());
            case Value anythingElse -> throw Raised.cannotUseAction(anythingElse, "change");
        };
    }

    private Contribution contribution() {
        return Contribution.of(replacement, Optional.empty(), refinements.contains("only"), dup);
    }

    private Value replaceAcrossPart(RebolSeries stranded, Value limit) {
        Contribution contribution = contribution();
        if (contribution.isRefused()) {
            return stranded.clampToTail();
        }
        long taking = stranded.countUpTo(limit);
        Consumer<RebolSeries> insertion = prepareInsertion(stranded, contribution);
        RebolSeries series = stranded.clampToTail();
        if (taking < 0) {
            long back = Math.min(-taking, series.index() - 1L);
            series = series.atIndex((int) (series.index() - back));
            taking = back;
        }
        SeriesActions arms = (SeriesActions) Actions.of(series).orElseThrow();
        for (long gone = 0; gone < taking && !series.atTail(); gone++) {
            arms.takeOneOutAt(series.index());
        }
        int before = series.storageLength();
        insertion.accept(series.clampToTail());
        return series.atIndex(series.index() + series.storageLength() - before);
    }

    private Value overwrite(BinaryValue bytes, int[] octets) {
        for (int at = 0; at < octets.length; at++) {
            int where = bytes.index() + at;
            if (where > bytes.storage().length()) {
                bytes.storage().append(octets[at]);
            } else {
                bytes.storage().set(where, octets[at]);
            }
        }
        return bytes.atIndex(bytes.index() + octets.length);
    }

    private Value overwrite(AnyStringValue text, String written) {
        int[] letters = written.codePoints().toArray();
        int overwrittenCount = Math.min(letters.length, text.lengthFromHere());
        for (int gone = 0; gone < overwrittenCount; gone++) {
            text.storage().removeAt(text.index());
        }
        for (int at = 0; at < letters.length; at++) {
            text.storage().insertAt(text.index() + at, letters[at]);
        }
        return text.atIndex(text.index() + letters.length);
    }

    private Value overwrite(VectorValue vector) {
        List<Value> numbers = collectNumbersAdded(vector);
        int asked = refinements.contains("part") ? partCount() : numbers.size();
        int removing = Math.max(0, Math.min(asked, vector.lengthFromHere()));
        for (int gone = 0; gone < removing; gone++) {
            vector.storage().removeAt(vector.index());
        }
        for (int at = numbers.size(); at > 0; at--) {
            vector.storage().insertAt(vector.index(),
                    VectorPath.encodeForStorage(vector.kind(), numbers.get(at - 1)));
        }
        return vector.atIndex(vector.index() + numbers.size());
    }

    private Value overwrite(AnyBlockValue block, List<Value> replacements) {
        for (int at = 0; at < replacements.size(); at++) {
            int where = block.index() + at;
            if (where <= block.storageLength()) {
                block.storage().set(where, replacements.get(at));
            } else {
                block.storage().insertAt(where, replacements.get(at));
            }
        }
        return block.atIndex(block.index() + replacements.size());
    }

    private Consumer<RebolSeries> prepareInsertion(RebolSeries subject, Contribution contribution) {
        return switch (subject) {
            case AnyBlockValue ignored -> {
                AnyBlockValue items = contribution.items();
                yield series -> ((AnyBlockValue) series).storage()
                        .spliceInAt(series.index(), items.remaining(), items.storage(), 1);
            }
            case AnyStringValue ignored -> {
                int[] letters = contribution.text().codePoints().toArray();
                yield series -> insertLetters((AnyStringValue) series, letters);
            }
            case BinaryValue ignored -> {
                int[] octets = contribution.octets();
                yield series -> ((BinaryValue) series).storage().insertAllAt(series.index(), octets);
            }
            case VectorValue vector -> {
                List<Value> numbers = collectNumbersAdded(vector);
                yield series -> insertNumbers((VectorValue) series, numbers);
            }
            case ImageValue ignored -> throw Raised.cannotUseAction(subject, "change");
            case GobValue ignored -> throw Raised.cannotUseAction(subject, "change");
        };
    }

    private static void insertLetters(AnyStringValue text, int[] letters) {
        for (int at = 0; at < letters.length; at++) {
            text.storage().insertAt(text.index() + at, letters[at]);
        }
    }

    private static void insertNumbers(VectorValue vector, List<Value> numbers) {
        for (int at = numbers.size(); at > 0; at--) {
            vector.storage().insertAt(vector.index(),
                    VectorPath.encodeForStorage(vector.kind(), numbers.get(at - 1)));
        }
    }

    private List<Value> collectNumbersAdded(VectorValue vector) {
        List<Value> once = vector.kind().collectNumbersContributedBy(replacement);
        long rounds = refinements.contains("dup")
                && dup.orElseGet(NoneValue::none) instanceof IntegerValue(long magnitude)
                ? magnitude
                : 1;
        List<Value> added = new ArrayList<>();
        for (long round = 0; round < rounds; round++) {
            added.addAll(once);
        }
        return added;
    }

    private int partCount() {
        Value limit = part.orElseGet(NoneValue::none);
        if (limit instanceof IntegerValue(long magnitude)) {
            return (int) magnitude;
        }
        if (limit instanceof RebolSeries upTo
                && replacement instanceof RebolSeries from
                && from.sharesStorageWith(upTo)) {
            return Math.abs(upTo.index() - from.index());
        }
        return EVERY_ONE;
    }

    private long countHowManyTimesOver() {
        return refinements.contains("dup")
                && dup.orElseGet(NoneValue::none) instanceof IntegerValue(long magnitude)
                ? Math.max(0, magnitude)
                : 1;
    }

    private void refuseGobChangeRefinements() {
        for (String unfinished : List.of("part", "only", "dup")) {
            if (refinements.contains(unfinished)) {
                throw Raised.of(EvaluationFailure.NOT_DONE);
            }
        }
    }
}
