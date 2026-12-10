package org.jebol.domain.host;

import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record DeclaredApp(OptionalInt colourRgb, GuiLook look) {

    public static final DeclaredApp NONE = new DeclaredApp(OptionalInt.empty(), GuiLook.MATERIAL);

    private static final Pattern THREE_PART_TUPLE = Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");
    private static final int LARGEST_PART = 255;

    public static DeclaredApp withLook(GuiLook look) {
        return new DeclaredApp(OptionalInt.empty(), look);
    }

    public static OptionalInt colourFromTuple(String written) {
        Matcher parts = THREE_PART_TUPLE.matcher(written.strip());
        if (!parts.matches()) {
            return OptionalInt.empty();
        }
        int red = Integer.parseInt(parts.group(1));
        int green = Integer.parseInt(parts.group(2));
        int blue = Integer.parseInt(parts.group(3));
        if (red > LARGEST_PART || green > LARGEST_PART || blue > LARGEST_PART) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(red << 16 | green << 8 | blue);
    }

    public static DeclaredApp fromWritten(String colour, String look) {
        return new DeclaredApp(colour == null ? OptionalInt.empty() : colourFromTuple(colour),
                look == null ? GuiLook.MATERIAL : GuiLook.fromWord(look).orElse(GuiLook.MATERIAL));
    }
}
