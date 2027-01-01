package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.OptionalNatives;
import dev.jebol.domain.value.DefaultNative;

import java.util.List;

public final class ViewPart implements OptionalNatives {

    @Override
    public String partName() {
        return "view";
    }

    @Override
    public List<DefaultNative> make(GrantedServices granted) {
        return List.of();
    }

    @Override
    public List<DefaultNative> makeCommands(GrantedServices granted) {
        return List.of(
                new RequestColorNative(granted),
                new InitTopWindowNative(granted),
                new CursorNative(granted),
                new ShowNative(granted),
                new GuiMetricNative(granted),
                new ShowSoftKeyboardNative(granted),
                new ShowPasswordKeyboardNative(granted),
                new CaptureFunctionKeysNative(granted),
                new ZoomWindowNative(granted),
                new CaretToOffsetNative(granted),
                new ColourSchemeNative(granted),
                new MaterialSchemeNative(),
                new OffsetToCaretNative(granted),
                new SizeTextNative(granted));
    }
}
