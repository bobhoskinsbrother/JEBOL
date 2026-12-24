package org.jebol.domain.eval;

import org.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

public final class SeriesChange {

    private static final int ONCE = 1;

    private final Value replacement;
    private final Set<String> refinements;
    private final Optional<Value> part;
    private final Optional<Value> dup;

    public SeriesChange(Value replacement, Set<String> refinements,
            Optional<Value> part, Optional<Value> dup) {
        this.replacement = replacement;
        this.refinements = refinements;
        this.part = part;
        this.dup = dup;
    }

    public Value change(Value subject) {
        if (subject instanceof StructValue struct) {
            return struct.changeBy(replacement);
        }
        if (subject instanceof ImageValue picture) {
            return ImageModification.modify(ImageModification.Kind.CHANGE, picture, replacement,
                    refinements.contains("only"), part, dup);
        }
        if (subject instanceof GobValue gob) {
            GobValue child = GobPath.requireChildWithin(gob, gob.index(), replacement);
            refuseGobChangeRefinements();
            gob.storage().insertChild(gob.index(), child);
            return gob.atIndex(gob.index() + 1);
        }
        dup.ifPresent(Asked::refuseWholeNumberPastInteger);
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
        return Contribution.of(replacement, Optional.empty(), refinements.contains("only"), countRepetitions());
    }

    private Value replaceAcrossPart(RebolSeries stranded, Value limit) {
        Contribution contribution = contribution();
        if (contribution.isRefused()) {
            return stranded.clampToTail();
        }
        SeriesPart replaced = stranded.clampToTail().partUpTo(limit);
        Consumer<RebolSeries> insertion = prepareInsertion(stranded, contribution);
        RebolSeries series = replaced.start().clampToTail();
        Actions.of(series).orElseThrow()
                .takeOutFrom(series.index(), Math.min(replaced.length(), series.lengthFromHere()));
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
        text.storage().removeFrom(text.index(), letters.length);
        text.storage().insertAllAt(text.index(), letters);
        return text.atIndex(text.index() + letters.length);
    }

    private Value overwrite(VectorValue vector) {
        List<Long> numbers = encodeNumbersAdded(vector);
        vector.storage().removeFrom(vector.index(), Math.min(numbers.size(), vector.lengthFromHere()));
        vector.storage().insertAllAt(vector.index(), numbers);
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
                yield series -> ((AnyStringValue) series).storage().insertAllAt(series.index(), letters);
            }
            case BinaryValue ignored -> {
                int[] octets = contribution.octets();
                yield series -> ((BinaryValue) series).storage().insertAllAt(series.index(), octets);
            }
            case VectorValue vector -> {
                List<Long> numbers = encodeNumbersAdded(vector);
                yield series -> ((VectorValue) series).storage().insertAllAt(series.index(), numbers);
            }
            case ImageValue ignored -> throw Raised.cannotUseAction(subject, "change");
            case GobValue ignored -> throw Raised.cannotUseAction(subject, "change");
        };
    }

    private List<Long> encodeNumbersAdded(VectorValue vector) {
        return collectNumbersAdded(vector).stream()
                .map(number -> VectorPath.encodeForStorage(vector.kind(), number))
                .collect(Lists.snapshot());
    }

    private List<Value> collectNumbersAdded(VectorValue vector) {
        List<Value> once = vector.kind().collectNumbersContributedBy(replacement, Optional.empty());
        int rounds = countRepetitions();
        List<Value> added = new ArrayList<>();
        for (int round = 0; round < rounds; round++) {
            added.addAll(once);
        }
        return added;
    }

    private int countRepetitions() {
        return dup.map(Int32::read).orElse(ONCE);
    }

    private void refuseGobChangeRefinements() {
        for (String unfinished : List.of("part", "only", "dup")) {
            if (refinements.contains(unfinished)) {
                throw Raised.of(EvaluationFailure.NOT_DONE);
            }
        }
    }
}
