package dev.jebol.domain.value;

import java.util.Optional;

public abstract class SourceStorage extends ProtectableStorage {

    private SourceOrigin origin;
    private long changesBeforeOriginWasTold;

    public abstract int length();

    public abstract int at(int oneBasedIndex);

    public void comesFrom(SourceOrigin told) {
        this.origin = told;
        this.changesBeforeOriginWasTold = changesAdmitted();
    }

    public Optional<SourceOrigin> originAt(int oneBasedIndex) {
        if (origin == null || changesAdmitted() != changesBeforeOriginWasTold) {
            return Optional.empty();
        }
        return Optional.of(new SourceOrigin(origin.file(), origin.firstLine() + countLinesEndedBefore(oneBasedIndex)));
    }

    private int countLinesEndedBefore(int oneBasedIndex) {
        int ended = 0;
        for (int at = 1; at < oneBasedIndex; at++) {
            boolean waitsForItsLineFeed = at(at) == '\r' && at < length() && at(at + 1) == '\n';
            if (at(at) == '\n' || at(at) == '\r' && !waitsForItsLineFeed) {
                ended++;
            }
        }
        return ended;
    }
}
