package org.jebol.domain.host;

public final class FramePixels {

    private static final int OPAQUE = 0xFF;
    private static final int BLACK_LUMA = 16;
    private static final int NO_CHROMA = 128;
    private static final int LUMA_SCALE = 298;
    private static final int RED_FROM_V = 409;
    private static final int GREEN_FROM_U = 100;
    private static final int GREEN_FROM_V = 208;
    private static final int BLUE_FROM_U = 516;
    private static final int ROUNDING = 128;
    private static final int FIXED_POINT_SHIFT = 8;

    private FramePixels() {
    }

    public static CameraFrame fromYuyv(byte[] data, int width, int height, int bytesPerLine) {
        byte[] into = new byte[width * height * 4];
        for (int row = 0; row < height; row++) {
            int line = row * bytesPerLine;
            for (int column = 0; column < width; column++) {
                int pair = line + (column / 2) * 4;
                int luma = data[pair + (column % 2) * 2] & 0xFF;
                int u = data[pair + 1] & 0xFF;
                int v = data[pair + 3] & 0xFF;
                writeFromLumaAndChroma(into, (row * width + column) * 4, luma, u, v);
            }
        }
        return new CameraFrame(new FrameSize(width, height), into);
    }

    public static CameraFrame fromBgra(byte[] data, int width, int height, int bytesPerRow) {
        byte[] into = new byte[width * height * 4];
        int stride = Math.abs(bytesPerRow);
        for (int row = 0; row < height; row++) {
            int storedRow = bytesPerRow < 0 ? height - 1 - row : row;
            int line = storedRow * stride;
            for (int column = 0; column < width; column++) {
                int from = line + column * 4;
                int to = (row * width + column) * 4;
                into[to] = data[from + 2];
                into[to + 1] = data[from + 1];
                into[to + 2] = data[from];
                into[to + 3] = (byte) OPAQUE;
            }
        }
        return new CameraFrame(new FrameSize(width, height), into);
    }

    public static CameraFrame fromYuvPlanes(byte[] luma, int lumaRowStride, byte[] u, byte[] v,
                                            int chromaRowStride, int chromaPixelStride, int width, int height) {
        byte[] into = new byte[width * height * 4];
        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                int chroma = (row / 2) * chromaRowStride + (column / 2) * chromaPixelStride;
                writeFromLumaAndChroma(into, (row * width + column) * 4,
                        luma[row * lumaRowStride + column] & 0xFF, u[chroma] & 0xFF, v[chroma] & 0xFF);
            }
        }
        return new CameraFrame(new FrameSize(width, height), into);
    }

    private static void writeFromLumaAndChroma(byte[] into, int at, int luma, int u, int v) {
        int c = LUMA_SCALE * (luma - BLACK_LUMA);
        int d = u - NO_CHROMA;
        int e = v - NO_CHROMA;
        into[at] = clampToOctet((c + RED_FROM_V * e + ROUNDING) >> FIXED_POINT_SHIFT);
        into[at + 1] = clampToOctet((c - GREEN_FROM_U * d - GREEN_FROM_V * e + ROUNDING) >> FIXED_POINT_SHIFT);
        into[at + 2] = clampToOctet((c + BLUE_FROM_U * d + ROUNDING) >> FIXED_POINT_SHIFT);
        into[at + 3] = (byte) OPAQUE;
    }

    private static byte clampToOctet(int channel) {
        return (byte) Math.clamp(channel, 0, OPAQUE);
    }
}
