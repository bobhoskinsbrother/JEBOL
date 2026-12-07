package org.jebol.domain.host;

public record FrameSize(int width, int height) {

    public FrameSize {
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("a frame is at least one pixel each way, not " + width + "x" + height);
        }
    }

    public long area() {
        return (long) width * height;
    }
}
