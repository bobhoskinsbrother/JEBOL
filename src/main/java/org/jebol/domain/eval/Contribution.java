package org.jebol.domain.eval;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

record Contribution(Value given, Optional<Integer> part, boolean whole, int times) {

    static Contribution of(Value given, Optional<Long> part, boolean whole, Optional<Value> times) {
        return new Contribution(given, part.map(Long::intValue), whole,
                times.map(asked -> (int) asked.asCountOfRepetitions()).orElse(1));
    }

    boolean isRefused() {
        return times < 0;
    }

    AnyBlockValue items() {
        BlockValue gathered = BlockValue.of(List.of());
        for (int round = 0; round < times; round++) {
            int end = gathered.storageLength() + 1;
            if (!whole && given instanceof AnyBlockValue several) {
                RebolSeries start = findStart(several);
                List<Value> wanted = ((AnyBlockValue) start).remaining().subList(0, countWanted(several));
                gathered.storage().spliceInAt(end, wanted, several.storage(), start.index());
            } else {
                gathered.storage().spliceInAt(end, List.of(findItem()), null, 1);
            }
        }
        return gathered;
    }

    String text() {
        String once = given instanceof RebolSeries series
                ? truncate(form(findStart(series)), part.map(ignored -> countWanted(series)))
                : truncate(form(given), part.filter(count -> count >= 0));
        return once.repeat(Math.max(0, times));
    }

    int[] octets() {
        int[] once = collectOctets();
        int[] repeated = new int[Math.multiplyExact(once.length, Math.max(0, times))];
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
        return part.filter(count -> count < 0)
                .map(count -> series.atIndex(Math.max(1, series.index() + count)))
                .orElse(series);
    }

    private int countWanted(RebolSeries series) {
        return part.map(count -> count < 0
                        ? series.index() - findStart(series).index()
                        : Math.min(count, series.lengthFromHere()))
                .orElseGet(series::lengthFromHere);
    }

    private static String form(Value value) {
        return value instanceof BlockValue several ? several.formEachItem() : Molder.form(value);
    }

    private static String truncate(String text, Optional<Integer> limit) {
        return limit.map(most -> text.substring(0, text.offsetByCodePoints(0,
                        Math.min(most, text.codePointCount(0, text.length())))))
                .orElse(text);
    }
}
