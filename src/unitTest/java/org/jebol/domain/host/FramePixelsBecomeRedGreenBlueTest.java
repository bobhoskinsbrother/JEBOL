package org.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class FramePixelsBecomeRedGreenBlueTest {

    private static final int WHITE_Y = 235;
    private static final int BLACK_Y = 16;
    private static final int NO_COLOUR = 128;
    private static final int[] RED_YUV = {81, 90, 240};
    private static final int[] BLUE_YUV = {41, 240, 110};

    private static int[] pixelAt(CameraFrame frame, int index) {
        byte[] bytes = frame.redGreenBlueAlpha();
        int at = index * 4;
        return new int[]{bytes[at] & 0xFF, bytes[at + 1] & 0xFF, bytes[at + 2] & 0xFF, bytes[at + 3] & 0xFF};
    }

    private static void assertNear(int[] pixel, int red, int green, int blue) {
        assertThat(pixel[0]).as("red").isCloseTo(red, within(3));
        assertThat(pixel[1]).as("green").isCloseTo(green, within(3));
        assertThat(pixel[2]).as("blue").isCloseTo(blue, within(3));
        assertThat(pixel[3]).as("alpha").isEqualTo(255);
    }

    private static byte[] bytes(int... values) {
        byte[] into = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            into[i] = (byte) values[i];
        }
        return into;
    }

    @Nested
    @DisplayName("YUYV, two pixels in four bytes, as V4L2 gives it")
    class Yuyv {

        @Test
        @DisplayName("studio white, black, red and blue become their RGB")
        void studioRange() {
            byte[] fourPixels = bytes(WHITE_Y, NO_COLOUR, BLACK_Y, NO_COLOUR,
                    RED_YUV[0], RED_YUV[1], RED_YUV[0], RED_YUV[2]);
            CameraFrame frame = FramePixels.fromYuyv(fourPixels, 4, 1, 8);
            assertNear(pixelAt(frame, 0), 255, 255, 255);
            assertNear(pixelAt(frame, 1), 0, 0, 0);
            assertNear(pixelAt(frame, 2), 255, 0, 0);
            assertNear(pixelAt(frame, 3), 255, 0, 0);
        }

        @Test
        @DisplayName("padding at the end of each line is skipped")
        void padding() {
            byte[] twoLines = bytes(WHITE_Y, NO_COLOUR, WHITE_Y, NO_COLOUR, 0, 0,
                    BLUE_YUV[0], BLUE_YUV[1], BLUE_YUV[0], BLUE_YUV[2], 0, 0);
            CameraFrame frame = FramePixels.fromYuyv(twoLines, 2, 2, 6);
            assertThat(frame.size()).isEqualTo(new FrameSize(2, 2));
            assertNear(pixelAt(frame, 1), 255, 255, 255);
            assertNear(pixelAt(frame, 2), 0, 0, 255);
        }
    }

    @Nested
    @DisplayName("BGRA, as the Mac's and Windows' frames lay it out")
    class Bgra {

        @Test
        @DisplayName("each pixel's bytes are reordered and made opaque, padding skipped")
        void reordered() {
            byte[] twoLines = bytes(255, 0, 0, 0, 0, 0, 255, 7, 99, 99,
                    0, 255, 0, 0, 10, 20, 30, 40, 99, 99);
            CameraFrame frame = FramePixels.fromBgra(twoLines, 2, 2, 10);
            assertThat(pixelAt(frame, 0)).containsExactly(0, 0, 255, 255);
            assertThat(pixelAt(frame, 1)).containsExactly(255, 0, 0, 255);
            assertThat(pixelAt(frame, 2)).containsExactly(0, 255, 0, 255);
            assertThat(pixelAt(frame, 3)).containsExactly(30, 20, 10, 255);
        }

        @Test
        @DisplayName("a frame stored bottom up, as a negative stride says, is turned the right way up")
        void bottomUp() {
            byte[] bottomRowFirst = bytes(0, 0, 255, 0, 255, 0, 0, 0);
            CameraFrame frame = FramePixels.fromBgra(bottomRowFirst, 1, 2, -4);
            assertThat(pixelAt(frame, 0)).containsExactly(0, 0, 255, 255);
            assertThat(pixelAt(frame, 1)).containsExactly(255, 0, 0, 255);
        }
    }

    @Nested
    @DisplayName("YUV 4:2:0 in three planes, as Android's YUV_420_888 gives it")
    class Planes {

        @Test
        @DisplayName("each two by two block shares one U and one V")
        void sharedChroma() {
            byte[] luma = bytes(RED_YUV[0], RED_YUV[0], WHITE_Y, WHITE_Y,
                    RED_YUV[0], RED_YUV[0], WHITE_Y, WHITE_Y);
            byte[] u = bytes(RED_YUV[1], NO_COLOUR);
            byte[] v = bytes(RED_YUV[2], NO_COLOUR);
            CameraFrame frame = FramePixels.fromYuvPlanes(luma, 4, u, v, 2, 1, 4, 2);
            assertNear(pixelAt(frame, 0), 255, 0, 0);
            assertNear(pixelAt(frame, 5), 255, 0, 0);
            assertNear(pixelAt(frame, 2), 255, 255, 255);
            assertNear(pixelAt(frame, 7), 255, 255, 255);
        }

        @Test
        @DisplayName("interleaved chroma, a pixel stride of two as NV21 shares, reads each its own")
        void interleaved() {
            byte[] luma = bytes(BLUE_YUV[0], BLUE_YUV[0], BLUE_YUV[0], BLUE_YUV[0]);
            byte[] uv = bytes(BLUE_YUV[1], BLUE_YUV[2]);
            byte[] vu = bytes(BLUE_YUV[2], BLUE_YUV[1]);
            CameraFrame frame = FramePixels.fromYuvPlanes(luma, 2, uv, vu, 2, 2, 2, 2);
            for (int pixel = 0; pixel < 4; pixel++) {
                assertNear(pixelAt(frame, pixel), 0, 0, 255);
            }
        }
    }
}
