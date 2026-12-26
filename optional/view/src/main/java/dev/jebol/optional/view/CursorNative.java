package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.host.ScreenCursor;
import dev.jebol.domain.value.ImageValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class CursorNative extends ScreenNative {

    public CursorNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "cursor";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("image", Set.of(IntegerValue.TYPE, ImageValue.TYPE, NoneValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            ScreenCursor chosen = cursorNamedBy(arguments.get(0));
            runThroughScreen(() -> evaluator.ports().screen().useCursor(chosen));
            return UnsetValue.unset();
        };
    }

    private ScreenCursor cursorNamedBy(Value given) {
        return switch (given) {
            case IntegerValue(long id) -> ScreenCursor.numbered(id);
            case ImageValue image -> ScreenCursor.painted(new ImagePort.Pixels(
                    image.storage().wide(), image.storage().high(), image.head().copyPixelsFromHere()));
            default -> new ScreenCursor.Hidden();
        };
    }
}
