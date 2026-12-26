package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.render.GobText;
import dev.jebol.domain.render.TextLines;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class CaretToOffsetNative extends TextMeasuringNative {

    public CaretToOffsetNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "caret-to-offset";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("gob", Set.of(GobValue.TYPE)),
                Parameter.of("element", Set.of(IntegerValue.TYPE, BlockValue.TYPE)),
                Parameter.of("position", Set.of(IntegerValue.TYPE, StringValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            GobText text = gobText((GobValue) arguments.get(0), evaluator);
            TextLines.CaretPlace placed = text.lines().caretPlace(
                    text.findRunAt(findPlaceInBlock(arguments.get(1))),
                    findCharacterBefore(arguments.get(2)),
                    text.layout(), text.findGobsOwnBox());
            return roundToWholePixels(placed.across(), placed.top());
        };
    }

    private int findPlaceInBlock(Value element) {
        return switch (element) {
            case IntegerValue(long place) -> (int) place;
            case AnyBlockValue atString -> atString.index();
            default -> 0;
        };
    }

    private int findCharacterBefore(Value position) {
        return switch (position) {
            case IntegerValue(long place) -> (int) place - 1;
            case AnyStringValue atCaret -> atCaret.index() - 1;
            default -> 0;
        };
    }
}
