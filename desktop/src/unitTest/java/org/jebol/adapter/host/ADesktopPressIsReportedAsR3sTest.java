package org.jebol.adapter.host;

import org.jebol.domain.host.PointerFlag;
import org.jebol.domain.host.ScreenEvent;
import org.jebol.domain.host.ScreenEventDetail;
import org.jebol.domain.host.ScreenEventType;
import org.jebol.domain.value.GobValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.event.InputEvent;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class ADesktopPressIsReportedAsR3sTest {

    private final GobValue window = GobValue.empty();
    private final DesktopScreen screen = DesktopScreen.confirmingWith(
            new ClasspathFiles(), () -> true, DesktopSystem.WINDOWS);

    private List<ScreenEvent> everyEvent() {
        List<ScreenEvent> taken = new ArrayList<>();
        for (Optional<ScreenEvent> next = screen.acceptNextEvent(); next.isPresent(); next = screen.acceptNextEvent()) {
            taken.add(next.get());
        }
        return taken;
    }

    private static ScreenEventDetail.Pointer at(int across, int down, PointerFlag... flags) {
        Set<PointerFlag> raised = EnumSet.noneOf(PointerFlag.class);
        raised.addAll(List.of(flags));
        return new ScreenEventDetail.Pointer(across, down, raised);
    }

    @Test
    @DisplayName("the main button presses and lifts as down and up")
    void theMainButtonIsDownAndUp() {
        screen.pressButton(1, 5, 6, 0, 1, window);
        screen.releaseButton(1, 5, 6, 0, window);

        assertThat(everyEvent()).extracting(ScreenEvent::type, ScreenEvent::detail).containsExactly(
                tuple(ScreenEventType.DOWN, at(5, 6)),
                tuple(ScreenEventType.UP, at(5, 6)));
    }

    @Test
    @DisplayName("the right button presses and lifts as alt-down and alt-up, as R3's host sends WM_RBUTTONDOWN")
    void theRightButtonIsAlt() {
        screen.pressButton(3, 5, 6, 0, 1, window);
        screen.releaseButton(3, 5, 6, 0, window);

        assertThat(everyEvent()).extracting(ScreenEvent::type)
                .containsExactly(ScreenEventType.ALT_DOWN, ScreenEventType.ALT_UP);
    }

    @Test
    @DisplayName("the middle button presses and lifts as aux-down and aux-up")
    void theMiddleButtonIsAux() {
        screen.pressButton(2, 5, 6, 0, 1, window);
        screen.releaseButton(2, 5, 6, 0, window);

        assertThat(everyEvent()).extracting(ScreenEvent::type)
                .containsExactly(ScreenEventType.AUX_DOWN, ScreenEventType.AUX_UP);
    }

    @ParameterizedTest(name = "click {0} says double: {1}")
    @CsvSource({"1, false", "2, true", "3, false", "4, true"})
    @DisplayName("a press says double on an even click count, as Windows alternates WM_LBUTTONDBLCLK and WM_LBUTTONDOWN")
    void anEvenClickSaysDouble(int clickCount, boolean saysDouble) {
        screen.pressButton(1, 5, 6, 0, clickCount, window);

        assertThat(everyEvent()).extracting(ScreenEvent::detail)
                .containsExactly(saysDouble ? at(5, 6, PointerFlag.DOUBLE) : at(5, 6));
    }

    @Test
    @DisplayName("a second right click says double too, as WM_RBUTTONDBLCLK does")
    void aSecondRightClickSaysDouble() {
        screen.pressButton(3, 5, 6, 0, 2, window);

        assertThat(everyEvent()).extracting(ScreenEvent::type, ScreenEvent::detail)
                .containsExactly(tuple(ScreenEventType.ALT_DOWN, at(5, 6, PointerFlag.DOUBLE)));
    }

    @Test
    @DisplayName("a press, a lift and a move say control and shift when they were held")
    void theKeysHeldAreSaid() {
        int both = InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK;

        screen.pressButton(1, 5, 6, both, 1, window);
        screen.movePointer(7, 8, InputEvent.SHIFT_DOWN_MASK, window);
        screen.releaseButton(1, 7, 8, InputEvent.CTRL_DOWN_MASK, window);

        assertThat(everyEvent()).extracting(ScreenEvent::detail).containsExactly(
                at(5, 6, PointerFlag.CONTROL, PointerFlag.SHIFT),
                at(7, 8, PointerFlag.SHIFT),
                at(7, 8, PointerFlag.CONTROL));
    }
}
