package org.jebol.domain.parse;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

final class CollectTarget {

    private final RebolSeries series;
    private int position;

    private CollectTarget(RebolSeries series, int position) {
        this.series = series;
        this.position = position;
    }

    static CollectTarget insertAt(RebolSeries series) {
        return new CollectTarget(series, series.index());
    }

    static CollectTarget appendTo(RebolSeries series) {
        return new CollectTarget(series, series.storageLength() + 1);
    }

    void write(List<Value> kept) {
        int lengthBefore = series.storageLength();
        switch (series) {
            case AnyBlockValue block -> writeItems(block, kept);
            case AnyStringValue text -> writeLetters(text, kept);
            default -> writeOctets((BinaryValue) series, kept);
        }
        position += series.storageLength() - lengthBefore;
    }

    private void writeItems(AnyBlockValue block, List<Value> kept) {
        for (int at = kept.size(); at > 0; at--) {
            block.storage().insertAt(position, kept.get(at - 1));
        }
    }

    private void writeLetters(AnyStringValue text, List<Value> kept) {
        int[] letters = kept.stream().map(Molder::form).collect(Collectors.joining()).codePoints().toArray();
        for (int at = letters.length; at > 0; at--) {
            text.storage().insertAt(position, letters[at - 1]);
        }
    }

    private void writeOctets(BinaryValue bytes, List<Value> kept) {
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
        bytes.storage().insertAllAt(position, octets.stream().mapToInt(Integer::intValue).toArray());
    }
}
