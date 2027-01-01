package dev.jebol.domain.host;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * What a window reported beside the type of event: where it happened, or which
 * key it was.
 *
 * <p>Specified in {@code spec/screen.allium}.
 */
public sealed interface ScreenEventDetail {

    /** A pointer's place in the drawable area, a new size, or a window's place. */
    record At(int across, int down) implements ScreenEventDetail {
    }

    record Pointer(int across, int down, Set<PointerFlag> flags) implements ScreenEventDetail {

        public Pointer {
            flags = flags.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(flags));
        }
    }

    /** A key that typed this character. */
    record Typed(int codepoint, HeldKeys held) implements ScreenEventDetail {

        public Typed(int codepoint) {
            this(codepoint, HeldKeys.NONE);
        }
    }

    /** A key that types nothing, by its name in {@code system/catalog}'s key list. */
    record NamedKey(String name, HeldKeys held) implements ScreenEventDetail {

        public NamedKey(String name) {
            this(name, HeldKeys.NONE);
        }
    }

    /** Where a wheel turned, and how far: the GUI reads the amount as its offset. */
    record Scrolled(int across, int down, int amount) implements ScreenEventDetail {
    }

    /**
     * Where a zoom or a rotation happened, and by how much: a zoom's scale factor or a rotation's
     * degrees, clockwise.
     */
    record Gestured(int across, int down, double amount, Set<PointerFlag> flags) implements ScreenEventDetail {

        public Gestured {
            flags = flags.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(flags));
        }
    }

    /** Where the app's history arrived: the place now current. */
    record Arrived(Place place) implements ScreenEventDetail {
    }

    /** Nothing beside the type: a close, or a key nothing names. */
    record NothingMore() implements ScreenEventDetail {
    }
}
