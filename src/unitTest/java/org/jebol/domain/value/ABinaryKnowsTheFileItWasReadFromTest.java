package org.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ABinaryKnowsTheFileItWasReadFromTest {

    private static final String FILE = "/app/main.reb";

    private static BinaryStorage readFromFile(String text) {
        BinaryStorage storage = new BinaryStorage(text.getBytes(StandardCharsets.UTF_8));
        storage.comesFrom(new SourceOrigin(FILE, 1));
        return storage;
    }

    @Test
    @DisplayName("a position in it is on the line its line endings say")
    void aPositionHasItsLine() {
        BinaryStorage storage = readFromFile("a\nb\r\nc\rd");

        assertThat(storage.originAt(1)).contains(new SourceOrigin(FILE, 1));
        assertThat(storage.originAt(2)).contains(new SourceOrigin(FILE, 1));
        assertThat(storage.originAt(3)).contains(new SourceOrigin(FILE, 2));
        assertThat(storage.originAt(6)).contains(new SourceOrigin(FILE, 3));
        assertThat(storage.originAt(8)).contains(new SourceOrigin(FILE, 4));
    }

    @Test
    @DisplayName("between a carriage return and its line feed the line has not ended")
    void betweenTheTwoTheLineHasNotEnded() {
        assertThat(readFromFile("a\r\nb").originAt(3)).contains(new SourceOrigin(FILE, 1));
    }

    @Test
    @DisplayName("a copy counts on from where it was taken")
    void aCopyCountsOn() {
        BinaryValue copied = (BinaryValue) new BinaryValue(readFromFile("a\nb\nc\nd"), 5)
                .copy(false, Set.of());

        assertThat(copied.storage().originAt(1)).contains(new SourceOrigin(FILE, 3));
        assertThat(copied.storage().originAt(3)).contains(new SourceOrigin(FILE, 4));
    }

    @Test
    @DisplayName("once it is changed it is no longer what the file holds")
    void aChangedOneComesFromNoFile() {
        BinaryStorage storage = readFromFile("a\nb");

        storage.append(10);

        assertThat(storage.originAt(1)).isEmpty();
    }

    @Test
    @DisplayName("one that was made and not read comes from no file")
    void aMadeOneComesFromNoFile() {
        assertThat(BinaryStorage.of(1, 10, 2).originAt(3)).isEmpty();
    }
}
