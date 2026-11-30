package org.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.lang.ref.PhantomReference;
import java.lang.ref.ReferenceQueue;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Isolated
class RecycleCountsEveryBufferItCollectsTest {

    private static final long BYTES_IN_THE_BUFFER = 20_000_000;

    private static final int OTHER_REFERENCES_DYING_WITH_IT = 200_000;

    private static final int COLLECTIONS_TRIED = 20;

    private static List<PhantomReference<Object>> referencesToDyingObjects(
            ReferenceQueue<Object> handedTo) {
        List<PhantomReference<Object>> references = new ArrayList<>();
        for (int made = 0; made < OTHER_REFERENCES_DYING_WITH_IT; made++) {
            references.add(new PhantomReference<>(new Object(), handedTo));
        }
        return references;
    }

    private static void reserveForBufferNothingKeeps() {
        SeriesMemory.reserve(new Object(), BYTES_IN_THE_BUFFER);
    }

    @Test
    @DisplayName("a dead buffer's bytes are given back however many other references the collector hands over with it")
    void givesBytesBackAmongManyOtherDyingReferences() {
        ReferenceQueue<Object> handedTo = new ReferenceQueue<>();
        for (int collection = 0; collection < COLLECTIONS_TRIED; collection++) {
            SeriesMemory.collectNow();
            long before = SeriesMemory.countBytesHeld();
            reserveForBufferNothingKeeps();
            List<PhantomReference<Object>> others = referencesToDyingObjects(handedTo);

            SeriesMemory.collectNow();

            assertThat(SeriesMemory.countBytesHeld() - before)
                    .as("collection %d, with %d other references dying", collection, others.size())
                    .isLessThan(BYTES_IN_THE_BUFFER);
        }
    }
}
