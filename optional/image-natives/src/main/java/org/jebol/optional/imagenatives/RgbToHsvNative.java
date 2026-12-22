package org.jebol.optional.imagenatives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.natives.ColourNative;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.TupleValue;

import java.util.List;
import java.util.Set;

final class RgbToHsvNative extends ColourNative {

    private static final double HUE_WHEEL_SIXTH = 42.5;

    private static final double GREEN_STARTS_AT = 85.0;

    private static final double BLUE_STARTS_AT = 170.0;

    @Override
    public String nativeName() {
        return "rgb-to-hsv";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("rgb", Set.of(TupleValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                recolourTuple((TupleValue) arguments.get(0), this::convertRgbToHsv);
    }

    private int[] convertRgbToHsv(int[] rgb) {
        int red = rgb[0];
        int green = rgb[1];
        int blue = rgb[2];
        int largest = Math.max(red, Math.max(green, blue));
        int smallest = Math.min(red, Math.min(green, blue));
        if (largest == 0 || largest == smallest) {
            return new int[] {0, 0, largest};
        }
        double spread = largest - smallest;
        int saturation = (int) (255.0 * spread / largest);
        double hue;
        if (largest == red) {
            hue = HUE_WHEEL_SIXTH * (green - blue) / spread;
        } else if (largest == green) {
            hue = GREEN_STARTS_AT + HUE_WHEEL_SIXTH * (blue - red) / spread;
        } else {
            hue = BLUE_STARTS_AT + HUE_WHEEL_SIXTH * (red - green) / spread;
        }
        return new int[] {wrapNegativeHueRatherThanClamping(hue), saturation, largest};
    }

    private int wrapNegativeHueRatherThanClamping(double hue) {
        return (int) hue & 0xFF;
    }
}
