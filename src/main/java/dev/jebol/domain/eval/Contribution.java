package dev.jebol.domain.eval;

import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.BlockStorage;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.SeriesPart;
import dev.jebol.domain.value.Value;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

record Contribution(Value given, Optional<Integer> part, boolean whole, int times) {

    static Contribution of(Value given, Optional<Long> part, boolean whole, int times) {
        return new Contribution(given, part.map(Long::intValue), whole, times);
    }

    boolean isRefused() {
        return times < 0;
    }

    AnyBlockValue items() {
        if (whole || !(given instanceof AnyBlockValue several)) {
            return repeatItems(List.of(findItem()), null, 1);
        }
        RebolSeries start = findStart(several);
        List<Value> wanted = ((AnyBlockValue) start).remaining().subList(0, countWanted(several));
        return repeatItems(wanted, several.storage(), start.index());
    }

    private AnyBlockValue repeatItems(List<Value> items, BlockStorage source, int startingAt) {
        refuseMoreThanSeriesHolds(items.size());
        BlockValue gathered = BlockValue.of(List.of());
        for (int round = 0; round < times && !items.isEmpty(); round++) {
            gathered.storage().spliceInAt(gathered.storageLength() + 1, items, source, startingAt);
        }
        return gathered;
    }

    private void refuseMoreThanSeriesHolds(int lengthOfOne) {
        if ((long) lengthOfOne * times > Integer.MAX_VALUE) {
            throw Raised.of(EvaluationFailure.PAST_END);
        }
    }

    String text() {
        String once = given instanceof RebolSeries series
                ? truncate(SeriesContents.formContribution(findStart(series)), part.map(ignored -> countWanted(series)))
                : truncate(SeriesContents.formContribution(given), part.filter(count -> count >= 0));
        refuseMoreThanSeriesHolds(once.length());
        return once.repeat(Math.max(0, times));
    }

    int[] octets() {
        int[] once = collectOctets();
        refuseMoreThanSeriesHolds(once.length);
        int[] repeated = new int[once.length * Math.max(0, times)];
        for (int at = 0; at < repeated.length; at += once.length) {
            System.arraycopy(once, 0, repeated, at, once.length);
        }
        return repeated;
    }

    private int[] collectOctets() {
        if (part.isEmpty()) {
            return SeriesContents.collectOctetsContributedBy(given);
        }
        if (!(given instanceof RebolSeries series)) {
            int[] octets = SeriesContents.collectOctetsContributedBy(given);
            return part.get() < 0 ? octets : Arrays.copyOf(octets, Math.min(part.get(), octets.length));
        }
        if (given instanceof AnyStringValue) {
            return SeriesContents.collectOctetsContributedBy(findStart(series), countWanted(series));
        }
        int[] octets = SeriesContents.collectOctetsContributedBy(findStart(series));
        return Arrays.copyOf(octets, Math.min(countWanted(series), octets.length));
    }

    private Value findItem() {
        return given instanceof AnyBlockValue several ? (Value) findStart(several) : given;
    }

    private RebolSeries findStart(RebolSeries series) {
        return measurePart(series).start();
    }

    private int countWanted(RebolSeries series) {
        return measurePart(series).length();
    }

    private SeriesPart measurePart(RebolSeries series) {
        return series.measurePart(part.map(IntegerValue::of));
    }

    private static String truncate(String text, Optional<Integer> limit) {
        return limit.map(most -> text.substring(0, text.offsetByCodePoints(0,
                        Math.min(most, text.codePointCount(0, text.length())))))
                .orElse(text);
    }
}
