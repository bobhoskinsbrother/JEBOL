package org.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LibraryOrderTest {

    private static final String THE_CORES_ORDER = """
            # the first group
            base.reb

            sys.reb -> sys
              tail.reb
            """;

    private record Part(String fileName, String loadsAfter) implements OptionalLibraryFile {
    }

    @Test
    @DisplayName("with no optional part the order is the core's, without its comments and blank lines")
    void keepsTheCoresOrder() {
        assertThat(LibraryOrder.arrange(THE_CORES_ORDER, List.of()))
                .containsExactly("base.reb", "sys.reb -> sys", "tail.reb");
    }

    @Test
    @DisplayName("an optional file loads straight after the file it names")
    void putsAnOptionalFileAfterTheOneItNames() {
        assertThat(LibraryOrder.arrange(THE_CORES_ORDER, List.of(new Part("mine.reb", "base.reb"))))
                .containsExactly("base.reb", "mine.reb", "sys.reb -> sys", "tail.reb");
    }

    @Test
    @DisplayName("an optional file can follow a system file, and the last file")
    void followsAMarkedFileAndTheLast() {
        assertThat(LibraryOrder.arrange(THE_CORES_ORDER,
                List.of(new Part("last.reb", "tail.reb"), new Part("middle.reb", "sys.reb"))))
                .containsExactly("base.reb", "sys.reb -> sys", "middle.reb", "tail.reb", "last.reb");
    }

    @Test
    @DisplayName("two files after the same one load by name, whichever the classpath gave first")
    void ordersNeighboursByName() {
        Part first = new Part("a.reb", "base.reb");
        Part second = new Part("b.reb", "base.reb");

        assertThat(LibraryOrder.arrange(THE_CORES_ORDER, List.of(second, first)))
                .isEqualTo(LibraryOrder.arrange(THE_CORES_ORDER, List.of(first, second)))
                .containsExactly("base.reb", "a.reb", "b.reb", "sys.reb -> sys", "tail.reb");
    }

    @Test
    @DisplayName("a file that names one the core does not load is refused, naming both")
    void refusesAnUnknownPlace() {
        assertThatThrownBy(() -> LibraryOrder.arrange(THE_CORES_ORDER, List.of(new Part("mine.reb", "gone.reb"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mine.reb")
                .hasMessageContaining("gone.reb");
    }

    @Test
    @DisplayName("a file the core already loads is refused, so no file loads twice")
    void refusesAFileTheCoreLoads() {
        assertThatThrownBy(() -> LibraryOrder.arrange(THE_CORES_ORDER, List.of(new Part("tail.reb", "base.reb"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("tail.reb");
    }
}
