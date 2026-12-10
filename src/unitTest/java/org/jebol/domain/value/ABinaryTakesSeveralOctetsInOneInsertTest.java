package org.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ABinaryTakesSeveralOctetsInOneInsertTest {

    @Test
    @DisplayName("the octets go in where asked, in their order, the rest moving up behind them")
    void insertsInOrderInTheMiddle() {
        BinaryStorage storage = BinaryStorage.of(9, 8);
        storage.insertAllAt(2, new int[] {1, 2, 3});
        assertThat(storage.snapshot()).containsExactly(9, 1, 2, 3, 8);
    }

    @Test
    @DisplayName("at the head and past the tail alike")
    void insertsAtTheHeadAndPastTheTail() {
        BinaryStorage storage = BinaryStorage.of(5);
        storage.insertAllAt(1, new int[] {1, 2});
        storage.insertAllAt(4, new int[] {7});
        assertThat(storage.snapshot()).containsExactly(1, 2, 5, 7);
    }

    @Test
    @DisplayName("growing well past the room it had")
    void growsPastItsRoom() {
        BinaryStorage storage = new BinaryStorage();
        int[] many = new int[1000];
        for (int at = 0; at < many.length; at++) {
            many[at] = at % 256;
        }
        storage.insertAllAt(1, many);
        storage.insertAllAt(1, new int[] {255});
        assertThat(storage.length()).isEqualTo(1001);
        assertThat(storage.at(1)).isEqualTo(255);
        assertThat(storage.at(2)).isZero();
        assertThat(storage.at(1001)).isEqualTo(999 % 256);
    }

    @Test
    @DisplayName("a value that is not an octet is refused, and nothing goes in")
    void refusesWhatIsNotAnOctet() {
        BinaryStorage storage = BinaryStorage.of(1);
        assertThatThrownBy(() -> storage.insertAllAt(1, new int[] {2, 256}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(storage.snapshot()).containsExactly(1);
    }
}
