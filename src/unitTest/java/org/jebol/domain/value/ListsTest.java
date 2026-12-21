package org.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ListsTest {

    @Test
    @DisplayName("first and last read the current ends of the supplied view")
    void followsChangesToAView() {
        List<String> view = new ArrayList<>(List.of("outside", "one", "two")).subList(1, 3);
        assertThat(Lists.first(view)).isEqualTo("one");
        assertThat(Lists.last(view)).isEqualTo("two");

        view.remove(0);
        assertThat(Lists.first(view)).isEqualTo("two");
        assertThat(Lists.last(view)).isEqualTo("two");
    }

    @Test
    @DisplayName("neither end exists on an empty list")
    void missingEnds() {
        assertThatThrownBy(() -> Lists.first(List.of())).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> Lists.last(List.of())).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("a stream snapshot keeps order, duplicates and nulls and cannot be changed through either list")
    void theSnapshotIsIndependentAndUnmodifiable() {
        List<String> source = new ArrayList<>(List.of("first", "last", "first"));
        source.add(1, null);
        List<String> snapshot = source.stream().collect(Lists.snapshot());

        source.clear();

        assertThat(snapshot).containsExactly("first", null, "last", "first");
        assertThatThrownBy(() -> snapshot.set(0, "other")).isInstanceOf(UnsupportedOperationException.class);
    }
}
