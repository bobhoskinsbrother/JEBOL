package dev.jebol.domain.eval;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class WeakListTest {

    private static final int MANY = 1_000;

    @Test
    @DisplayName("the newest is taken first, and each is taken once")
    void takesNewestFirst() {
        WeakList<Object> list = new WeakList<>();
        Object first = new Object();
        Object second = new Object();
        list.add(first);
        list.add(second);

        assertThat(list.takeNewest()).containsSame(second);
        assertThat(list.takeNewest()).containsSame(first);
        assertThat(list.takeNewest()).isEmpty();
    }

    @Test
    @DisplayName("what is removed is not taken, and an equal object beside it is")
    void removesTheVeryObject() {
        WeakList<List<Integer>> list = new WeakList<>();
        List<Integer> removed = new ArrayList<>(List.of(1));
        List<Integer> equalToIt = new ArrayList<>(List.of(1));
        list.add(equalToIt);
        list.add(removed);

        list.remove(removed);

        assertThat(list.takeNewest()).containsSame(equalToIt);
        assertThat(list.takeNewest()).isEmpty();
    }

    @Test
    @DisplayName("more than are first tidied are all kept while something holds them")
    void keepsWhatIsHeld() {
        WeakList<Object> list = new WeakList<>();
        List<Object> held = IntStream.range(0, 1_000).mapToObj(each -> new Object()).toList();
        held.forEach(list::add);

        for (int at = held.size() - 1; at >= 0; at--) {
            assertThat(list.takeNewest()).containsSame(held.get(at));
        }
    }

    @Test
    @DisplayName("what nothing holds is let go of, so a list added to for ever stays small")
    void staysSmall() {
        WeakList<Object> list = new WeakList<>();
        for (int each = 0; each < MANY; each++) {
            list.add(new Object());
        }

        while (list.size() >= MANY) {
            System.gc();
            list.add(new Object());
        }

        assertThat(list.size()).isLessThan(MANY);
    }
}
