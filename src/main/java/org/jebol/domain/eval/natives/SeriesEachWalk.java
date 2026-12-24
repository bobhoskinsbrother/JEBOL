package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Actions;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

final class SeriesEachWalk extends EachWalk {

    private final RebolSeries series;
    private int kept;
    private int settled;

    SeriesEachWalk(RebolSeries series) {
        this.series = series;
    }

    @Override
    int length() {
        return series.lengthFromHere();
    }

    @Override
    Value readFor(AnyWordValue name, int at, int howManyTaken) {
        return series.readItemAt(series.index() + at);
    }

    @Override
    int step(int at, int howManyTaken, boolean isLastName) {
        return at + 1;
    }

    @Override
    Value markPlace(int at) {
        return series.atIndex(Math.min(series.index() + at, series.storageLength() + 1));
    }

    @Override
    void refuseRemovalIfProtected() {
        if (hasMore()) {
            series.refuseChangeIfProtected();
        }
    }

    @Override
    void keepRound() {
        int howMany = Math.max(0, Math.min(next(), length()) - roundStart());
        if (kept < roundStart() && howMany > 0) {
            Actions.of(series).orElseThrow()
                    .moveItems(series.index() + roundStart(), series.index() + kept, howMany);
        }
        kept += next() - roundStart();
        settled = next();
    }

    @Override
    void dropRound() {
        settled = next();
    }

    @Override
    void closeGap() {
        if (kept < settled) {
            Actions.of(series).orElseThrow().takeOutFrom(series.index() + kept, countRemoved());
        }
    }

    @Override
    int countRemoved() {
        return settled - kept;
    }
}
