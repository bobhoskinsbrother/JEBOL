package org.jebol.domain.host;

import java.util.Arrays;

public record CameraFrame(FrameSize size, byte[] redGreenBlueAlpha) {

    public CameraFrame {
        if (redGreenBlueAlpha.length != size.area() * 4) {
            throw new IllegalArgumentException("a " + size.width() + "x" + size.height() + " frame holds "
                    + size.area() * 4 + " bytes, not " + redGreenBlueAlpha.length);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CameraFrame(FrameSize otherSize, byte[] otherPixels)
                && size.equals(otherSize)
                && Arrays.equals(redGreenBlueAlpha, otherPixels);
    }

    @Override
    public int hashCode() {
        return 31 * size.hashCode() + Arrays.hashCode(redGreenBlueAlpha);
    }

    @Override
    public String toString() {
        return "CameraFrame[" + size.width() + "x" + size.height() + "]";
    }
}
