package dev.jebol.domain.value;

import java.util.Optional;

public final class ImageModification {

    public enum Kind { APPEND, INSERT, CHANGE }

    private record Extent(int wide, int high) {

        static final Extent NONE = new Extent(0, 0);

        boolean isEmpty() {
            return wide == 0 || high == 0;
        }
    }

    private static final int CHANNELS = 4;
    private static final int FULL = 0xFF;

    private final Kind kind;
    private final ImageValue picture;
    private final ImageStorage pixels;
    private final Value given;
    private final boolean isColourOnly;
    private final Optional<Value> part;
    private final Optional<Value> count;
    private final int width;
    private final int column;
    private final int row;

    private int start;
    private int repeats = 1;
    private int taken = 1;
    private Extent filled = Extent.NONE;
    private Extent copied = Extent.NONE;

    private ImageModification(Kind kind, ImageValue picture, Value given, boolean isColourOnly,
            Optional<Value> part, Optional<Value> count) {
        this.kind = kind;
        this.picture = picture;
        this.pixels = picture.storage();
        this.given = given;
        this.isColourOnly = isColourOnly && kind == Kind.CHANGE;
        this.part = part;
        this.count = count;
        this.width = pixels.wide();
        this.start = kind == Kind.APPEND ? pixels.length() : Math.min(picture.index() - 1, pixels.length());
        this.column = width == 0 ? 0 : start % width;
        this.row = width == 0 ? 0 : start / width;
    }

    public static ImageValue modify(Kind kind, ImageValue picture, Value given, boolean isColourOnly,
            Optional<Value> part, Optional<Value> count) {
        return new ImageModification(kind, picture, given, isColourOnly, part, count).modify();
    }

    private ImageValue modify() {
        if (width == 0) {
            return picture;
        }
        refuseItemsNotTuples();
        if (isCountEmpty() || isPartEmpty()) {
            return picture;
        }
        long added = (long) repeats * taken;
        if (kind != Kind.CHANGE) {
            pixels.insertWhiteAt(start + 1, added);
        }
        write();
        return kind == Kind.APPEND ? picture.head() : picture.standAt(start + added + 1);
    }

    private void refuseItemsNotTuples() {
        if (given instanceof BlockValue items) {
            for (Value item : items.remaining()) {
                if (!(item instanceof TupleValue)) {
                    throw Raised.of(EvaluationFailure.INVALID_ARG, item);
                }
            }
        }
    }

    private boolean isCountEmpty() {
        if (count.isEmpty()) {
            return false;
        }
        switch (count.get()) {
            case IntegerValue times -> repeats = Math.max(Int32.read(times), 0);
            case PairValue(double wide, double high) -> {
                filled = clipToPicture((int) wide, (int) high);
                if (kind == Kind.INSERT) {
                    repeats = filled.high() * width;
                }
                return filled.isEmpty();
            }
            case Value refused -> throw refuseType(refused);
        }
        return repeats == 0;
    }

    private boolean isPartEmpty() {
        if (part.isPresent()) {
            return isAskedPartEmpty(part.get());
        }
        switch (given) {
            case ImageValue source -> copyRectangle(source.storage().wide(), source.storage().high());
            case BinaryValue octets -> taken = octets.lengthFromHere() / CHANNELS;
            case BlockValue colours -> taken = colours.lengthFromHere();
            case IntegerValue ignored -> { }
            case TupleValue ignored -> { }
            default -> throw refuseType(given);
        }
        return false;
    }

    private boolean isAskedPartEmpty(Value asked) {
        return switch (given) {
            case BinaryValue octets -> {
                taken = Math.max(0, countPixels(octets, asked));
                yield false;
            }
            case ImageValue source -> isRectangleEmpty(source, asked);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, given);
        };
    }

    private int countPixels(BinaryValue octets, Value asked) {
        return switch (asked) {
            case IntegerValue wanted -> Int32.read(wanted);
            case BinaryValue end -> (end.index() - octets.index()) / CHANNELS;
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        };
    }

    private boolean isRectangleEmpty(ImageValue source, Value asked) {
        switch (asked) {
            case IntegerValue wanted -> {
                taken = Math.max(Int32.read(wanted), 0);
                return false;
            }
            case PairValue(double wide, double high) -> copyRectangle((int) wide, (int) high);
            case ImageValue end -> {
                int endWidth = end.storage().wide();
                if (endWidth == 0) {
                    throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
                }
                int apart = end.index() - source.index();
                copyRectangle(Math.min(apart, source.storage().wide()), Math.max(apart / endWidth, 1));
            }
            default -> throw refuseType(asked);
        }
        return copied.isEmpty();
    }

    private void copyRectangle(int wide, int high) {
        copied = clipToPicture(wide, high);
        if (kind == Kind.INSERT) {
            taken = copied.high() * width;
        }
    }

    private Extent clipToPicture(int wide, int high) {
        int rows = Math.max(high, 0);
        return new Extent(
                Math.min(Math.max(wide, 0), width - column),
                kind == Kind.INSERT ? rows : Math.max(0, Math.min(rows, pixels.high() - row)));
    }

    private void write() {
        switch (given) {
            case IntegerValue(long alpha) -> {
                if (alpha != (alpha & FULL)) {
                    throw Raised.of(EvaluationFailure.OUT_OF_RANGE, given);
                }
                fill(at -> pixels.setAlphaAt(at, (int) alpha));
            }
            case TupleValue colour -> {
                int[] channels = readChannels(colour, FULL);
                fill(at -> write(at, channels, !isColourOnly));
            }
            case ImageValue source -> writeRectangle(source.storage());
            case BinaryValue octets -> writeRun(offset -> readChannels(octets, offset), !isColourOnly);
            case BlockValue colours -> writeRun(offset -> readChannelsTransparently(colours, offset), true);
            default -> throw refuseType(given);
        }
    }

    private interface PixelWriter {
        void writeAt(int oneBasedPixel);
    }

    private interface PixelReader {
        int[] readAt(int offset);
    }

    private void fill(PixelWriter writer) {
        if (filled.isEmpty()) {
            int end = Math.min(start + repeats, pixels.length());
            for (int at = start; at < end; at++) {
                writer.writeAt(at + 1);
            }
            return;
        }
        for (int down = 0; down < filled.high(); down++) {
            for (int across = 0; across < filled.wide(); across++) {
                int at = start + down * width + across;
                if (at < pixels.length()) {
                    writer.writeAt(at + 1);
                }
            }
        }
    }

    private void writeRun(PixelReader reader, boolean writesAlpha) {
        int run = Math.min(taken, pixels.length() - start);
        for (int round = 0; round < repeats; round++) {
            for (int offset = 0; offset < run; offset++) {
                int at = start + round * run + offset;
                if (at >= pixels.length()) {
                    return;
                }
                write(at + 1, reader.readAt(offset), writesAlpha);
            }
        }
    }

    private void writeRectangle(ImageStorage source) {
        for (int down = 0; down < Math.min(copied.high(), pixels.high() - row); down++) {
            for (int across = 0; across < copied.wide(); across++) {
                int from = down * source.wide() + across + 1;
                if (from <= source.length()) {
                    int into = (row + down) * width + column + across + 1;
                    int[] channels = source.readPixelAt(from);
                    pixels.setColourAt(into, channels[0], channels[1], channels[2]);
                    pixels.setAlphaAt(into, channels[3]);
                }
            }
        }
    }

    private void write(int oneBasedPixel, int[] channels, boolean writesAlpha) {
        pixels.setColourAt(oneBasedPixel, channels[0], channels[1], channels[2]);
        if (writesAlpha) {
            pixels.setAlphaAt(oneBasedPixel, channels[3]);
        }
    }

    private static int[] readChannels(BinaryValue octets, int offset) {
        int[] channels = new int[CHANNELS];
        for (int channel = 0; channel < CHANNELS; channel++) {
            int at = offset * CHANNELS + channel;
            channels[channel] = at < octets.lengthFromHere() ? octets.storage().at(octets.index() + at) : 0;
        }
        return channels;
    }

    private static int[] readChannelsTransparently(BlockValue colours, int offset) {
        int[] channels = readChannels((TupleValue) colours.remaining().get(offset), 0);
        channels[3] = FULL - channels[3];
        return channels;
    }

    private static int[] readChannels(TupleValue colour, int alphaWhenAbsent) {
        int[] segments = colour.segments();
        int[] channels = {0, 0, 0, alphaWhenAbsent};
        System.arraycopy(segments, 0, channels, 0, Math.min(segments.length, CHANNELS));
        return channels;
    }

    private static Raised refuseType(Value refused) {
        return Raised.of(EvaluationFailure.INVALID_TYPE, refused.datatype());
    }
}
