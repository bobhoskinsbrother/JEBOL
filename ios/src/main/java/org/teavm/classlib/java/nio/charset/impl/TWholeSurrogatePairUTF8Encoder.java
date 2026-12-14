package org.teavm.classlib.java.nio.charset.impl;

import org.teavm.classlib.java.nio.charset.TCharset;
import org.teavm.classlib.java.nio.charset.TCoderResult;

public class TWholeSurrogatePairUTF8Encoder extends TBufferedEncoder {

    private static final float AVERAGE_BYTES_PER_CHAR = 1.1f;
    private static final float MOST_BYTES_PER_CHAR = 3f;
    private static final int LARGEST_ONE_BYTE = 0x7F;
    private static final int LARGEST_TWO_BYTES = 0x7FF;
    private static final int LARGEST_THREE_BYTES = 0xFFFF;

    public TWholeSurrogatePairUTF8Encoder(TCharset charset) {
        super(charset, AVERAGE_BYTES_PER_CHAR, MOST_BYTES_PER_CHAR);
    }

    @Override
    protected TCoderResult arrayEncode(char[] in, int inPos, int inSize, byte[] out, int outPos, int outSize,
            Controller controller) {
        int read = inPos;
        int written = outPos;
        TCoderResult result = null;
        while (read < inSize && written < outSize) {
            char unit = in[read];
            if (Character.isLowSurrogate(unit)) {
                result = TCoderResult.malformedForLength(1);
                break;
            }
            int codePoint = unit;
            int unitsRead = 1;
            if (Character.isHighSurrogate(unit)) {
                if (read + 1 >= inSize) {
                    if (!controller.hasMoreInput()) {
                        result = TCoderResult.UNDERFLOW;
                    }
                    break;
                }
                char low = in[read + 1];
                if (!Character.isLowSurrogate(low)) {
                    result = TCoderResult.malformedForLength(1);
                    break;
                }
                codePoint = Character.toCodePoint(unit, low);
                unitsRead = 2;
            }
            int length = encodedLength(codePoint);
            if (written + length > outSize) {
                if (!controller.hasMoreOutput(length)) {
                    result = TCoderResult.OVERFLOW;
                }
                break;
            }
            written = putCodePoint(codePoint, length, out, written);
            read += unitsRead;
        }
        controller.setInPosition(read);
        controller.setOutPosition(written);
        return result;
    }

    private static int encodedLength(int codePoint) {
        if (codePoint <= LARGEST_ONE_BYTE) {
            return 1;
        }
        if (codePoint <= LARGEST_TWO_BYTES) {
            return 2;
        }
        return codePoint <= LARGEST_THREE_BYTES ? 3 : 4;
    }

    private static int putCodePoint(int codePoint, int length, byte[] out, int at) {
        if (length == 1) {
            out[at] = (byte) codePoint;
            return at + 1;
        }
        int lead = switch (length) {
            case 2 -> 0xC0;
            case 3 -> 0xE0;
            default -> 0xF0;
        };
        out[at] = (byte) (lead | codePoint >> 6 * (length - 1));
        for (int following = 1; following < length; following++) {
            out[at + following] = (byte) (0x80 | codePoint >> 6 * (length - 1 - following) & 0x3F);
        }
        return at + length;
    }
}
