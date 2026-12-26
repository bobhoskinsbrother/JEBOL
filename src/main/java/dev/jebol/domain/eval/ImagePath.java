package dev.jebol.domain.eval;

import dev.jebol.domain.value.*;

public final class ImagePath {

    private ImagePath() {
    }

    public static Value read(ImageValue image, Value selector) {
        if (selector instanceof WordValue field) {
            return describeImage(image, field);
        }
        int place = findPlace(image, selector);
        return place == RebolSeries.NO_PLACE ? NoneValue.none() : image.readItemAt(place);
    }

    static int findPlace(ImageValue image, Value selector) {
        return switch (selector) {
            case PairValue coordinate -> findPlaceCounted(image, image.countStepsTo(coordinate, true));
            case IntegerValue ignored -> image.findPlaceCounted(Int32.read(selector));
            case DecimalValue ignored -> image.findPlaceCounted(Int32.read(selector));
            case LogicValue ignored -> image.findPlaceCounted(Int32.readPosition(selector));
            default -> throw Raised.of(EvaluationFailure.INVALID_PATH, image, selector);
        };
    }

    private static int findPlaceCounted(ImageValue image, long steps) {
        return steps == (int) steps ? image.findPlaceCounted((int) steps) : RebolSeries.NO_PLACE;
    }

    static void write(ImageValue image, int pixelFromHead, Value written) {
        ImageStorage storage = image.storage();
        if (pixelFromHead < 1 || pixelFromHead > storage.length()) {
            throw Raised.of(EvaluationFailure.BAD_PATH_SET);
        }
        if (written instanceof TupleValue colour) {
            int[] parts = colour.segments();
            storage.setColourAt(pixelFromHead,
                    partOr(parts, 0, 0), partOr(parts, 1, 0), partOr(parts, 2, 0));
            storage.setAlphaAt(pixelFromHead, partOr(parts, 3, OPAQUE_WHERE_NO_FOURTH_PART));
            return;
        }
        int alpha = readAlphaFrom(written);
        storage.setAlphaAt(pixelFromHead, alpha);
    }

    static void writeThroughPath(ImageValue image, Value selector, Value written) {
        if (selector instanceof WordValue field) {
            writeWholePicture(image, field, written);
            return;
        }
        int place = findPlace(image, selector);
        if (place == RebolSeries.NO_PLACE) {
            throw Raised.of(EvaluationFailure.BAD_PATH_SET, image, selector);
        }
        write(image, place, written);
    }

    private static void writeWholePicture(
            ImageValue image, AnyWordValue field, Value written) {

        switch (field.canonical()) {
            case "size" -> reshapeTo(image, field, written);
            case "rgb", "color" -> fillEveryPixel(image, field, written, 0, 1, 2);
            case "rgba", "rgbo" -> fillEveryPixel(image, field, written, 0, 1, 2, 3);
            case "bgra", "bgro" -> fillEveryPixel(image, field, written, 2, 1, 0, 3);
            case "argb", "orgb" -> fillEveryPixel(image, field, written, 3, 0, 1, 2);
            case "abgr", "obgr" -> fillEveryPixel(image, field, written, 3, 2, 1, 0);
            case "luminosity", "gray" -> fillSameByteEverywhere(image, field, written);
            case "alpha" -> fillOneChannel(image, field, written, 4);
            case "opacity" -> fillOpacity(image, field, written);
            case "red" -> fillOneChannel(image, field, written, 1);
            case "green" -> fillOneChannel(image, field, written, 2);
            case "blue" -> fillOneChannel(image, field, written, 3);
            default -> throw Raised.of(EvaluationFailure.INVALID_PATH, image, field);
        }
    }

    private static void reshapeTo(ImageValue image, AnyWordValue field, Value written) {
        if (!(written instanceof PairValue asked) || (int) asked.x() <= 0) {
            throw Raised.of(EvaluationFailure.BAD_PATH_SET, image, field);
        }
        int across = (int) asked.x();
        image.storage().reshape(across, countWholeRowsPixelsMake(image, asked, across));
    }

    private static int countWholeRowsPixelsMake(
            ImageValue image, PairValue asked, int across) {
        return Math.min((int) asked.y(), image.storage().length() / across);
    }

    private static void fillEveryPixel(
            ImageValue image, AnyWordValue field, Value written, int... order) {

        if (octetsFromValue(written) instanceof int[] laid) {
            layOver(image, laid, order);
            return;
        }
        int[] parts = written instanceof TupleValue colour
                ? readColourLaidOutBy(order, colour)
                : makeGreyParts(readByteOrRefuse(image, field, written), order.length);
        for (int pixel = image.index(); pixel <= image.storageLength(); pixel++) {
            for (int which = 0; which < order.length; which++) {
                image.storage().setChannelAt(pixel, order[which] + 1, partOr(parts, which, 0));
            }
        }
    }

    private static int[] readColourLaidOutBy(int[] order, TupleValue colour) {
        if (order.length == EVERY_CHANNEL && colour.segments().length != EVERY_CHANNEL) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, colour);
        }
        return colour.segments();
    }

    private static int stopAtWhicheverRunsOutFirst(int given, int pixelsLeft) {
        return Math.min(given, pixelsLeft);
    }

    private static int[] makeGreyParts(int grey, int channels) {
        return channels > 3
                ? new int[] {grey, grey, grey, grey}
                : new int[] {grey, grey, grey};
    }

    private static void fillSameByteEverywhere(ImageValue image, AnyWordValue field, Value written) {
        if (octetsFromValue(written) instanceof int[] greys) {
            int pixels = stopAtWhicheverRunsOutFirst(
                    greys.length, image.lengthFromHere());
            for (int step = 0; step < pixels; step++) {
                image.storage().setColourAt(image.index() + step,
                        greys[step], greys[step], greys[step]);
            }
            return;
        }
        int grey = readByteOrRefuse(image, field, written);
        for (int pixel = image.index(); pixel <= image.storageLength(); pixel++) {
            image.storage().setColourAt(pixel, grey, grey, grey);
            image.storage().setAlphaAt(pixel, grey);
        }
    }

    private static void fillOpacity(ImageValue image, AnyWordValue field, Value written) {
        if (octetsFromValue(written) instanceof int[] laid) {
            int pixels = stopAtWhicheverRunsOutFirst(
                    laid.length, image.lengthFromHere());
            for (int step = 0; step < pixels; step++) {
                image.storage().setAlphaAt(image.index() + step,
                        convertAlphaToOpacity(laid[step]));
            }
            return;
        }
        int octet = readByteOrRefuse(image, field, written);
        for (int pixel = image.index(); pixel <= image.storageLength(); pixel++) {
            image.storage().setAlphaAt(pixel, convertAlphaToOpacity(octet));
        }
    }

    private static void fillOneChannel(ImageValue image, AnyWordValue field, Value written, int channel) {
        if (octetsFromValue(written) instanceof int[] laid) {
            int pixels = stopAtWhicheverRunsOutFirst(
                    laid.length, image.lengthFromHere());
            for (int step = 0; step < pixels; step++) {
                image.storage().setChannelAt(image.index() + step, channel, laid[step]);
            }
            return;
        }
        int octet = readByteOrRefuse(image, field, written);
        for (int pixel = image.index(); pixel <= image.storageLength(); pixel++) {
            image.storage().setChannelAt(pixel, channel, octet);
        }
    }

    private static void layOver(ImageValue image, int[] laid, int[] order) {
        int pixels = stopAtWhicheverRunsOutFirst(
                laid.length / order.length, image.lengthFromHere());
        for (int step = 0; step < pixels; step++) {
            for (int which = 0; which < order.length; which++) {
                image.storage().setChannelAt(image.index() + step,
                        order[which] + 1, laid[step * order.length + which]);
            }
        }
    }

    private static int[] octetsFromValue(Value written) {
        if (written instanceof BinaryValue binary) {
            int[] octets = new int[binary.lengthFromHere()];
            for (int at = 0; at < octets.length; at++) {
                octets[at] = binary.storage().at(binary.index() + at);
            }
            return octets;
        }
        if (written instanceof VectorValue vector && vector.kind().bytes() == 1) {
            java.util.List<Value> numbers = vector.listRemaining();
            int[] octets = new int[numbers.size()];
            for (int at = 0; at < octets.length; at++) {
                octets[at] = numbers.get(at) instanceof IntegerValue(long magnitude)
                        ? (int) magnitude & 0xFF
                        : 0;
            }
            return octets;
        }
        return null;
    }

    private static int readByteOrRefuse(ImageValue image, AnyWordValue field, Value written) {
        if (!(written instanceof IntegerValue(long magnitude))) {
            throw Raised.of(EvaluationFailure.BAD_PATH_SET, image, field);
        }
        if (magnitude < 0 || magnitude > 255) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, field);
        }
        return (int) magnitude;
    }

    static void writeOneChannel(ImageValue image, int pixelFromHead, int channel, Value written) {
        if (!(written instanceof IntegerValue(long magnitude))
                || magnitude < 0 || magnitude > 255) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, written);
        }
        if (channel < 1 || channel > EVERY_CHANNEL) {
            throw Raised.of(EvaluationFailure.BAD_PATH_SET);
        }
        image.storage().setChannelAt(pixelFromHead, channel, (int) magnitude);
    }

    private static int partOr(int[] parts, int at, int otherwise) {
        return at < parts.length ? parts[at] : otherwise;
    }

    private static int readAlphaFrom(Value written) {
        long octet = switch (written) {
            case IntegerValue number -> number.magnitude();
            case CharacterValue letter -> letter.codepoint();
            default -> -1;
        };
        if (octet < 0 || octet > 255) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, written);
        }
        return (int) octet;
    }

    private static Value describeImage(ImageValue image, AnyWordValue field) {
        return switch (field.canonical()) {
            case "size" -> image.size();
            case "width" -> IntegerValue.of(image.storage().wide());
            case "height" -> IntegerValue.of(image.storage().high());
            case "rgb" -> readChannels(image, 0, 1, 2);
            case "bgr" -> readChannels(image, 2, 1, 0);
            case "rgba", "rgbo" -> readChannels(image, 0, 1, 2, 3);
            case "bgra", "bgro" -> readChannels(image, 2, 1, 0, 3);
            case "argb", "orgb" -> readChannels(image, 3, 0, 1, 2);
            case "abgr", "obgr" -> readChannels(image, 3, 2, 1, 0);
            case "alpha" -> readChannels(image, 3);
            case "opacity" -> opacityBytes(image);
            case "red" -> readChannels(image, 0);
            case "green" -> readChannels(image, 1);
            case "blue" -> readChannels(image, 2);
            case "color" -> averageColour(image);
            case "luminosity" -> squeezeToOneBytePerPixel(image, ImagePath::luminosity);
            case "gray" -> squeezeToOneBytePerPixel(image, ImagePath::greyLevel);
            default -> throw Raised.cannotSelect(field);
        };
    }

    private static Value averageColour(ImageValue image) {
        int pixels = image.lengthFromHere();
        if (pixels == 0) {
            return TRANSPARENT_BLACK;
        }
        long red = 0;
        long green = 0;
        long blue = 0;
        long alpha = 0;
        for (int pixel = 1; pixel <= pixels; pixel++) {
            int[] channels = image.readPixelAt(pixel);
            red += channels[0];
            green += channels[1];
            blue += channels[2];
            alpha += channels[3];
        }
        return TupleValue.of((int) (red / pixels), (int) (green / pixels),
                (int) (blue / pixels), (int) (alpha / pixels));
    }

    private static final int EVERY_CHANNEL = 4;

    private static final int OPAQUE_WHERE_NO_FOURTH_PART = 255;

    private static final TupleValue TRANSPARENT_BLACK = TupleValue.of(0, 0, 0, 0);

    private static BinaryValue opacityBytes(ImageValue image) {
        int pixels = image.lengthFromHere();
        int[] octets = new int[pixels];
        for (int pixel = 1; pixel <= pixels; pixel++) {
            octets[pixel - 1] = convertAlphaToOpacity(image.readPixelAt(pixel)[3]);
        }
        return new BinaryValue(BinaryStorage.of(octets), 1);
    }

    private static int convertAlphaToOpacity(int alpha) {
        return 255 - alpha;
    }

    private static int luminosity(int red, int green, int blue) {
        return (int) (0.2126 * red + 0.7152 * green + 0.0722 * blue);
    }

    private static int greyLevel(int red, int green, int blue) {
        return (red + green + blue) / 3;
    }

    private static BinaryValue squeezeToOneBytePerPixel(
            ImageValue image, ThreeChannelsToOne squeeze) {

        int pixels = image.lengthFromHere();
        int[] octets = new int[pixels];
        for (int pixel = 1; pixel <= pixels; pixel++) {
            int[] channels = image.readPixelAt(pixel);
            octets[pixel - 1] = squeeze.of(channels[0], channels[1], channels[2]);
        }
        return new BinaryValue(BinaryStorage.of(octets), 1);
    }

    @FunctionalInterface
    private interface ThreeChannelsToOne {
        int of(int red, int green, int blue);
    }

    private static BinaryValue readChannels(ImageValue image, int... order) {
        int pixels = image.lengthFromHere();
        int[] octets = new int[pixels * order.length];
        int written = 0;
        for (int pixel = 1; pixel <= pixels; pixel++) {
            int[] channels = image.readPixelAt(pixel);
            for (int which : order) {
                octets[written++] = channels[which];
            }
        }
        return new BinaryValue(BinaryStorage.of(octets), 1);
    }
}
