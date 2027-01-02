package dev.jebol.adapter.host;

import dev.jebol.domain.host.HeldKeys;
import dev.jebol.domain.host.ScreenEvent;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.value.GobValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

import static org.assertj.core.api.Assertions.assertThat;

class AWindowsKeysSayWhatWasHeldTest {

    private static final char DELETE_CHARACTER = 127;

    private final GobValue window = GobValue.empty();
    private final DesktopScreen screen =
            DesktopScreen.confirmingWith(new ClasspathFiles(), () -> true, DesktopSystem.X11);

    private ScreenEvent press(int keyCode, int modifiers, char typed) {
        screen.pressKey(keyCode, modifiers, typed, window);
        ScreenEvent heard = screen.acceptNextEvent().orElseThrow();
        assertThat(screen.acceptNextEvent()).isEmpty();
        return heard;
    }

    @ParameterizedTest(name = "modifiers {0}: Control {1}, Shift {2}")
    @CsvSource({
            "0, false, false",
            InputEvent.CTRL_DOWN_MASK + ", true, false",
            InputEvent.SHIFT_DOWN_MASK + ", false, true",
            (InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK) + ", true, true",
            InputEvent.ALT_DOWN_MASK + ", false, false",
    })
    @DisplayName("a key says whether Control and Shift were held")
    void saysWhatWasHeld(int modifiers, boolean control, boolean shift) {
        HeldKeys held = new HeldKeys(control, shift);

        assertThat(press(KeyEvent.VK_RIGHT, modifiers, KeyEvent.CHAR_UNDEFINED).detail())
                .isEqualTo(new ScreenEventDetail.NamedKey("right", held));
        assertThat(press(KeyEvent.VK_TAB, modifiers, '\t').detail())
                .isEqualTo(new ScreenEventDetail.Typed('\t', held));
    }

    @Test
    @DisplayName("Enter is the character 13 on a desktop, as in a browser and on a phone")
    void enterIsCarriageReturn() {
        assertThat(press(KeyEvent.VK_ENTER, 0, '\n').detail())
                .isEqualTo(new ScreenEventDetail.Typed('\r', HeldKeys.NONE));
        assertThat(press(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK, '\n').detail())
                .isEqualTo(new ScreenEventDetail.Typed('\r', new HeldKeys(false, true)));
        assertThat(press(KeyEvent.VK_J, InputEvent.CTRL_DOWN_MASK, '\n').detail())
                .isEqualTo(new ScreenEventDetail.Typed('\n', new HeldKeys(true, false)));
    }

    @ParameterizedTest(name = "Command and {0} is the character {1}")
    @CsvSource({"a, 1", "c, 3", "v, 22", "x, 24"})
    @DisplayName("on a Mac, Command with A, C, V or X is the character that Control makes of it")
    void takesCommandForControl(char letter, int code) {
        DesktopScreen mac = DesktopScreen.confirmingWith(new ClasspathFiles(), () -> true, DesktopSystem.MACOS);

        mac.pressKey(KeyEvent.getExtendedKeyCodeForChar(letter), InputEvent.META_DOWN_MASK, letter, window);

        assertThat(mac.acceptNextEvent().orElseThrow().detail()).isEqualTo(new ScreenEventDetail.Typed(code));
    }

    @Test
    @DisplayName("on a Mac, any other letter with Command types nothing")
    void typesNothingWithCommand() {
        DesktopScreen mac = DesktopScreen.confirmingWith(new ClasspathFiles(), () -> true, DesktopSystem.MACOS);

        mac.pressKey(KeyEvent.VK_S, InputEvent.META_DOWN_MASK, 's', window);

        assertThat(mac.acceptNextEvent()).isEmpty();
    }

    @Test
    @DisplayName("Delete is the key named delete, not the character 127")
    void namesDelete() {
        ScreenEvent heard = press(KeyEvent.VK_DELETE, 0, DELETE_CHARACTER);

        assertThat(heard.type()).isEqualTo(ScreenEventType.CONTROL);
        assertThat(heard.detail()).isEqualTo(new ScreenEventDetail.NamedKey("delete"));
    }
}
